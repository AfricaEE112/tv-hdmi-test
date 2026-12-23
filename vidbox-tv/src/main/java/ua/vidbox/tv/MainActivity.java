package ua.vidbox.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Головний екран: вкладки вгорі й вміст під ними. */
public class MainActivity extends Activity {

    private static final String[] TABS = {"Головна", "Фільми", "Серіали", "Аніме", "Пошук", "Налаштування"};
    private static final int HOME = 0, SEARCH = 4;

    private FrameLayout content, stage;
    private final List<TextView> tabs = new ArrayList<>();
    private int tab = HOME;
    private TextView clock;

    private Library lib;
    private String server;      // звідки цей список
    private boolean loading, needReload;
    private final View[] pages = new View[TABS.length];
    private final String[] genre = new String[TABS.length];
    private boolean quiet;      // фокус переносимо самі — вкладки не перемикати

    // афіша на головній
    private ImageView heroImg;
    private TextView heroTitle, heroFacts, heroDesc;
    private Runnable heroPending;
    private String heroId = "";
    private final Map<String, String> descs = new HashMap<>();
    private ScrollView homeScroll;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        String forced = getIntent().getStringExtra("server");     // перевірка на емуляторі: адреса одразу
        if (App.app.prefs.server().isEmpty() || forced != null) {
            Intent c = new Intent(this, ConnectActivity.class);
            if (forced != null) c.putExtra("server", forced);
            startActivity(c);
            finish();
            return;
        }
        server = App.app.prefs.server();
        build();
        load();
        Updater.checkAndPrompt(this, false);
        Updater.showWhatsNewIfUpdated(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        boolean forced = intent.getStringExtra("server") != null;
        if (forced || !App.app.prefs.server().equals(server)) {      // вибрали іншу Хату — усе спочатку
            setIntent(intent);
            recreate();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (needReload) {
            needReload = false;
            load();
        }
        tickClock();
    }

    @Override
    protected void onPause() {
        super.onPause();
        needReload = true;          // повернулись із плеєра — «Продовжити» могло змінитись
        if (clock != null) clock.removeCallbacks(clockTick);
    }

    // ── каркас ──
    private void build() {
        FrameLayout root = new FrameLayout(this);
        stage = heroStage();
        root.addView(stage, Ui.frame(-1, Ui.u(400), Gravity.TOP));
        LinearLayout col = Ui.vbox(this);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = Ui.hbox(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.u(44), Ui.u(14), Ui.u(52), Ui.u(6));
        Ui.noClip(bar);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        bar.addView(logo, Ui.lin(Ui.u(30), Ui.u(30), Ui.u(8), 0, Ui.u(16), 0));
        tabs.clear();
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = Ui.button(this, TABS[i], v -> focusContent());
            t.setPadding(Ui.u(14), Ui.u(7), Ui.u(14), Ui.u(7));
            tabs.add(t);
            bar.addView(t, Ui.lin(-2, -2, 0, 0, Ui.u(4), 0));
        }
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        clock = Ui.text(this, "", 15, Ui.pal.mute);
        bar.addView(clock);
        col.addView(bar, Ui.lin(-1, -2));

        content = new FrameLayout(this);
        col.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        styleTabs();
        message("Завантажую…", false);
    }

    private void styleTabs() {
        for (int i = 0; i < tabs.size(); i++) {
            final int idx = i;
            Ui.chosen(tabs.get(i), i == tab);
            tabs.get(i).setOnFocusChangeListener((v, has) -> {
                if (quiet || !has) return;
                if (tab != idx) show(idx);
                if (idx == HOME && homeScroll != null) homeScroll.smoothScrollTo(0, 0);
            });
        }
    }

    private void tickClock() {
        if (clock == null) return;
        clock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        clock.removeCallbacks(clockTick);
        clock.postDelayed(clockTick, 20_000);
    }

    private final Runnable clockTick = this::tickClock;

    private void message(String text, boolean withButtons) {
        content.removeAllViews();
        stage.setVisibility(View.GONE);
        LinearLayout l = Ui.vbox(this);
        l.setGravity(Gravity.CENTER);
        TextView t = Ui.text(this, text, 18, Ui.pal.mute);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(0, 1.3f);
        l.addView(t, Ui.lin(Ui.u(700), -2));
        if (withButtons) {
            LinearLayout btns = Ui.hbox(this);
            btns.setGravity(Gravity.CENTER);
            TextView again = Ui.button(this, "Спробувати ще", v -> {
                message("Завантажую…", false);
                load();
            });
            btns.addView(again, Ui.lin(-2, -2, 0, 0, Ui.u(14), 0));
            btns.addView(Ui.button(this, "Знайти Хату в мережі", v -> openConnect()));
            l.addView(btns, Ui.lin(-1, -2, 0, Ui.u(24), 0, 0));
            Ui.noClip(btns);
            again.post(again::requestFocus);
        }
        content.addView(l, new FrameLayout.LayoutParams(-1, -1));
    }

    private void openConnect() {
        startActivity(new Intent(this, ConnectActivity.class));
    }

    // ── дані ──
    private void load() {
        if (loading) return;
        loading = true;
        App.bg(this, () -> {
            App.awaitPings();
            return App.app.api.library();
        }, l -> {
            loading = false;
            App.app.cfg = l.cfg;
            if (lib != null && lib.raw.equals(l.raw)) return;     // нічого не змінилось — екран не чіпаємо
            boolean first = lib == null;
            lib = l;
            // що було у фокусі, туди й повернемось
            View f = content.findFocus();
            boolean inTabs = focusedTab() >= 0;
            Object row = null;
            String id = null;
            if (f != null && f.getParent() instanceof Cards.TvRecycler) {
                Cards.TvRecycler rv = (Cards.TvRecycler) f.getParent();
                row = rv.getTag();
                id = ((Cards.Holder) rv.getChildViewHolder(f)).item.id;
            }
            boolean typing = tab == SEARCH && !first;             // набраний запит не губимо
            for (int i = 0; i < pages.length; i++) if (i != SEARCH || !typing) pages[i] = null;
            if (typing) return;
            show(tab);
            if (inTabs && !first) return;
            View back = row == null ? null : content.findViewWithTag(row);
            if (!(back instanceof Cards.TvRecycler) || !Cards.focus((Cards.TvRecycler) back, id)) focusContent();
        }, e -> {
            loading = false;
            if (lib == null) message("Кінотеатр не відповідає (" + App.app.prefs.server().replace("http://", "") + ").\n"
                    + "Перевірте, що Хата ввімкнена, а кінотеатр увімкнено в її панелі, розділ «Кіно».", true);
            else Nav.toast(this, "Хата не відповідає: список може бути застарілим");
        });
    }

    // ── вкладки ──
    private void show(int idx) {
        tab = idx;
        styleTabs();
        if (lib == null) return;
        View p = pages[idx];
        if (p == null) {
            switch (idx) {
                case HOME: p = homePage(); break;
                case 1: p = listPage(idx, lib.films); break;
                case 2: p = listPage(idx, lib.shows); break;
                case 3: p = listPage(idx, lib.anime); break;
                case SEARCH: p = searchPage(); break;
                default: p = settingsPage(); break;
            }
            pages[idx] = p;
        }
        stage.setVisibility(idx == HOME && !lib.all.isEmpty() ? View.VISIBLE : View.GONE);
        if (content.findFocus() != null) {
            // інакше Android сам віддасть фокус першій вкладці й перемкне на «Головну»
            quiet = true;
            tabs.get(idx).requestFocus();
            quiet = false;
        }
        content.removeAllViews();
        content.addView(p, new FrameLayout.LayoutParams(-1, -1));
    }

    private int focusedTab() {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).isFocused()) return i;
        return -1;
    }

    private void focusContent() {
        content.post(() -> {
            View first = firstFocusable(content);
            if (first != null) first.requestFocus();
            else tabs.get(tab).requestFocus();
        });
    }

    private static View firstFocusable(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.isFocusable() && !(v instanceof ScrollView)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = firstFocusable(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP && e.getAction() == KeyEvent.ACTION_DOWN && focusedTab() < 0) {
            // угору зі сторінки — на її ж вкладку, а не на ту, що випадково опинилась над карткою
            View f = getCurrentFocus(), to = f == null ? null : f.focusSearch(View.FOCUS_UP);
            if (to instanceof TextView && tabs.contains(to)) {
                tabs.get(tab).requestFocus();
                return true;
            }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && e.getAction() == KeyEvent.ACTION_DOWN && focusedTab() >= 0) {
            focusContent();          // з вкладки — на початок сторінки
            return true;
        }
        if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_UP) return true;
        int ft = focusedTab();
        if (ft < 0 && lib != null) tabs.get(tab).requestFocus();          // з вмісту — на вкладку
        else if (ft > 0) tabs.get(HOME).requestFocus();                   // з іншої вкладки — на головну
        else finish();
        return true;
    }

    // ── Головна ──
    /** Тло афіші: широка картинка праворуч угорі, що розчиняється вліво й донизу. */
    private FrameLayout heroStage() {
        FrameLayout f = new FrameLayout(this);
        heroImg = new ImageView(this);
        heroImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(heroImg, Ui.frame(Ui.u(700), -1, Gravity.END));
        View left = new View(this);
        left.setBackground(Ui.fade(GradientDrawable.Orientation.LEFT_RIGHT, 1f, 0.55f, 0.1f));
        f.addView(left, Ui.frame(Ui.u(701), -1, Gravity.END));
        View down = new View(this);
        down.setBackground(Ui.fade(GradientDrawable.Orientation.TOP_BOTTOM, 0.45f, 0.1f, 1f));
        f.addView(down, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    private View homePage() {
        if (lib.all.isEmpty()) return empty("Зала готова, фільмів ще немає.\nПокладіть відео в теки «Фільми», «Серіали» й «Аніме» на Хаті, і вони з'являться тут.");
        LinearLayout page = Ui.vbox(this);
        LinearLayout info = Ui.vbox(this);
        info.setPadding(Ui.u(52), Ui.u(16), 0, 0);
        heroTitle = Ui.title(this, "", 34);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(heroTitle, Ui.lin(Ui.u(560), -2));
        heroFacts = Ui.text(this, "", 14, Ui.pal.acc2);
        Ui.oneLine(heroFacts);
        info.addView(heroFacts, Ui.lin(Ui.u(560), -2, 0, Ui.u(8), 0, 0));
        heroDesc = Ui.text(this, "", 14, Ui.pal.fg);
        heroDesc.setMaxLines(3);
        heroDesc.setLineSpacing(0, 1.2f);
        heroDesc.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(heroDesc, Ui.lin(Ui.u(520), -2, 0, Ui.u(8), 0, 0));
        page.addView(info, Ui.lin(-1, Ui.u(184)));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        homeScroll = sv;
        LinearLayout rows = Ui.vbox(this);
        Ui.noClip(rows);
        rows.setPadding(0, 0, 0, Ui.u(60));
        sv.addView(rows);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        List<Title> cont = new ArrayList<>(), unseen = new ArrayList<>();
        for (Title t : lib.all) if (t.started()) cont.add(t);
        for (Title t : lib.films) if (!t.done && t.pos == 0) unseen.add(t);
        Comparator<Title> recent = (a, b) -> Double.compare(b.at, a.at), added = (a, b) -> Double.compare(b.added, a.added);
        cont = top(cont, recent);
        List<Title> fresh = top(lib.all, added);
        addRow(rows, "Продовжити перегляд", cont, true);
        addRow(rows, "Нещодавно додане", fresh, false);
        addRow(rows, "Фільми, яких ще не бачили", top(unseen, (a, b) -> Double.compare(b.rating, a.rating)), false);
        addRow(rows, "Серіали", top(lib.shows, recent.thenComparing(added)), false);
        addRow(rows, "Аніме", top(lib.anime, recent.thenComparing(added)), false);
        heroId = "";
        hero(cont.isEmpty() ? fresh.get(0) : cont.get(0), 0);
        return page;
    }

    private static List<Title> top(List<Title> l, Comparator<Title> c) {
        List<Title> s = new ArrayList<>(l);
        Collections.sort(s, c);
        return s.subList(0, Math.min(24, s.size()));
    }

    private void addRow(LinearLayout rows, String name, List<Title> list, boolean wide) {
        if (list.isEmpty()) return;
        View head = Cards.header(this, name, "");
        List<Cards.Item> items = new ArrayList<>();
        for (Title t : list) {
            Runnable focus = () -> {
                hero(t, 140);
                homeScroll.post(() -> homeScroll.smoothScrollTo(0, head.getTop()));     // заголовок рядка завжди видно
            };
            items.add(wide ? Nav.resume(this, t, focus) : Nav.poster(this, t, focus));
        }
        rows.addView(head);
        Cards.TvRecycler rv = Cards.row(this, items, wide ? 208 : 112);
        rv.setTag(name);
        rows.addView(rv);
    }

    private void hero(Title t, int delayMs) {
        if (heroPending != null) heroTitle.removeCallbacks(heroPending);
        if (t.id.equals(heroId)) return;
        heroPending = () -> {
            heroId = t.id;
            heroTitle.setText(t.title);
            heroFacts.setText(t.facts());
            String d = descs.get(t.id);
            heroDesc.setText(d == null ? "" : d);
            App.app.img.load(heroImg, t.wideUrl(), Ui.u(700), Ui.u(400));
            if (d == null) App.bg(this, () -> App.app.api.title(t.id), full -> {
                if (!full.desc.isEmpty()) descs.put(t.id, full.desc);     // порожній опис ще може з'явитись
                if (t.id.equals(heroId)) heroDesc.setText(full.desc);
            }, e -> {
            });
        };
        if (delayMs == 0) heroPending.run();
        else heroTitle.postDelayed(heroPending, delayMs);
    }

    private View empty(String s) {
        TextView t = Ui.text(this, s, 18, Ui.pal.mute);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(0, 1.3f);
        return t;
    }

    // ── Фільми, Серіали, Аніме ──
    private static final String[] SORTS = {"new", "name", "year", "rate"};
    private static final String[] SORT_NAMES = {"Нещодавно додані", "За назвою", "За роком", "За оцінкою"};

    private static Comparator<Title> order(String sort) {
        switch (sort) {
            case "name": return Models.BY_NAME;
            case "year": return ((Comparator<Title>) (a, b) -> b.year - a.year).thenComparing(Models.BY_NAME);
            case "rate": return ((Comparator<Title>) (a, b) -> Double.compare(b.rating, a.rating)).thenComparing(Models.BY_NAME);
            default: return (a, b) -> Double.compare(b.added, a.added);
        }
    }

    private View listPage(int idx, List<Title> all) {
        if (all.isEmpty()) return empty(TABS[idx] + ": тут ще порожньо.\n" + (idx == 1 ? "Покладіть відео в теку «Фільми» на Хаті."
                : "Зробіть окрему теку всередині «" + TABS[idx] + "» на Хаті й покладіть туди серії."));
        LinearLayout page = Ui.vbox(this);
        LinearLayout ctl = Ui.hbox(this);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setPadding(Ui.u(52), Ui.u(10), Ui.u(52), Ui.u(4));
        Ui.noClip(ctl);
        TextView sortBtn = Ui.button(this, "", null), genreBtn = Ui.button(this, "", null);
        TextView count = Ui.text(this, "", 14, Ui.pal.mute);
        ctl.addView(sortBtn);
        ctl.addView(genreBtn, Ui.lin(-2, -2, Ui.u(12), 0, Ui.u(20), 0));
        ctl.addView(count);
        page.addView(ctl);
        Cards.TvRecycler grid = posterGrid();
        grid.setTag("grid" + idx);
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));

        Map<String, Integer> freq = new HashMap<>();
        for (Title t : all) for (String g : t.genres) freq.put(g, (freq.containsKey(g) ? freq.get(g) : 0) + 1);
        List<String> genres = new ArrayList<>(freq.keySet());
        Collections.sort(genres, (a, b) -> freq.get(b) - freq.get(a));
        genreBtn.setVisibility(genres.size() > 1 ? View.VISIBLE : View.GONE);
        genres.add(0, "Усі жанри");
        if (genre[idx] != null && !genres.contains(genre[idx])) genre[idx] = null;

        Runnable refresh = () -> {
            String sort = App.app.prefs.sort();
            sortBtn.setText(SORT_NAMES[Math.max(0, Arrays.asList(SORTS).indexOf(sort))]);
            genreBtn.setText(genre[idx] == null ? genres.get(0) : genre[idx]);
            List<Title> list = new ArrayList<>();
            for (Title t : all) if (genre[idx] == null || t.genres.contains(genre[idx])) list.add(t);
            Collections.sort(list, order(sort));
            count.setText(String.valueOf(list.size()));
            fill(grid, list);
        };
        sortBtn.setOnClickListener(v -> Nav.dialog(this).setTitle("Порядок").setItems(SORT_NAMES, (d, w) -> {
            App.app.prefs.sort(SORTS[w]);
            for (int i = 1; i <= 3; i++) if (i != idx) pages[i] = null;       // порядок спільний для всіх списків
            refresh.run();
        }).show());
        genreBtn.setOnClickListener(v -> Nav.dialog(this).setTitle("Жанр").setItems(genres.toArray(new String[0]), (d, w) -> {
            genre[idx] = w == 0 ? null : genres.get(w);
            refresh.run();
        }).show());
        refresh.run();
        return page;
    }

    private Cards.TvRecycler posterGrid() {
        return Cards.grid(this, new ArrayList<>(), 108, 7);
    }

    private void fill(Cards.TvRecycler grid, List<Title> list) {
        List<Cards.Item> items = new ArrayList<>();
        for (Title t : list) items.add(Nav.poster(this, t, null));
        ((Cards.Adapter) grid.getAdapter()).set(items);
        grid.scrollToPosition(0);
    }

    // ── Пошук ──
    private View searchPage() {
        LinearLayout page = Ui.vbox(this);
        EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setHint("Назва, актор, жанр або рік  (OK — клавіатура)");
        q.setTextColor(Ui.pal.fg);
        q.setHintTextColor(Ui.alpha(Ui.pal.mute, 0.7f));
        q.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.u(18));
        q.setInputType(InputType.TYPE_CLASS_TEXT);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        q.setPadding(Ui.u(18), Ui.u(11), Ui.u(18), Ui.u(11));
        q.setBackground(Ui.states(Ui.outline(Ui.pal.bg3, Ui.pal.acc, 2, 12), Ui.outline(Ui.pal.bg2, Ui.pal.line, 1, 12)));
        page.addView(q, Ui.lin(-1, -2, Ui.u(52), Ui.u(12), Ui.u(52), Ui.u(4)));
        TextView count = Ui.text(this, "", 14, Ui.pal.mute);
        count.setPadding(Ui.u(56), Ui.u(6), 0, 0);
        page.addView(count);
        Cards.TvRecycler grid = posterGrid();
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));

        q.setOnEditorActionListener((v, id, e) -> {
            boolean enter = e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (enter && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (id == EditorInfo.IME_ACTION_SEARCH || id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_ACTION_GO || enter) {
                InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (im != null) im.hideSoftInputFromWindow(q.getWindowToken(), 0);
                grid.post(() -> {
                    View f = firstFocusable(grid);
                    if (f != null) f.requestFocus();
                });
                return true;
            }
            return false;
        });
        q.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String text = flat(s.toString());
                List<Title> hit = new ArrayList<>();
                if (!text.isEmpty()) for (Title t : lib.all) if (matches(t, text)) hit.add(t);
                Collections.sort(hit, (a, b) -> {
                    int c = Boolean.compare(flat(b.title).startsWith(text), flat(a.title).startsWith(text));
                    return c != 0 ? c : Models.BY_NAME.compare(a, b);
                });
                count.setText(text.isEmpty() ? "" : hit.isEmpty() ? "Нічого не знайшлося. Спробуйте коротше або оригінальну назву." : "Знайдено: " + hit.size());
                fill(grid, hit);
            }
        });
        return page;
    }

    private static boolean matches(Title t, String text) {
        String hay = flat(t.title + " " + t.find + " " + TextUtils.join(" ", t.genres) + " " + t.year);
        for (String w : text.split(" ")) if (!hay.contains(w)) return false;
        return true;
    }

    private static String flat(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[’'ʼ`]", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    // ── Налаштування ──
    private View settingsPage() {
        ScrollView sv = new ScrollView(this);
        Ui.noClip(sv);
        LinearLayout l = Ui.vbox(this);
        Ui.noClip(l);
        l.setPadding(Ui.u(140), Ui.u(14), Ui.u(140), Ui.u(60));
        sv.addView(l);
        Prefs p = App.app.prefs;

        String[][] q = {{"auto", "Авто"}, {"orig", "Оригінал"}, {"1080", "1080p"}, {"720", "720p"}, {"480", "480p"}};
        TextView qv = new TextView(this);
        Runnable qShow = () -> {
            for (String[] x : q) if (x[0].equals(p.quality())) qv.setText(x[1]);
        };
        qShow.run();
        addSetting(l, "Якість відео", qv, v -> {
            String[] names = {"Авто: оригінал, а що телевізор не тягне, Хата перекодує",
                    "Оригінал: завжди сам файл", "1080p через Хату", "720p через Хату", "480p через Хату"};
            Nav.dialog(this).setTitle("Якість відео").setItems(names, (d, w) -> {
                p.quality(q[w][0]);
                qShow.run();
            }).show();
        });

        TextView sub = new TextView(this);
        sub.setText(p.subsOff() ? "Вимкнені" : "Увімкнені (українські першими)");
        addSetting(l, "Субтитри", sub, v -> {
            p.subsOff(!p.subsOff());
            sub.setText(p.subsOff() ? "Вимкнені" : "Увімкнені (українські першими)");
        });

        String[] sizes = {"Звичайні", "Великі", "Дуже великі"};
        TextView sz = new TextView(this);
        sz.setText(sizes[p.subsSize()]);
        addSetting(l, "Розмір субтитрів", sz, v -> {
            p.subsSize((p.subsSize() + 1) % 3);
            sz.setText(sizes[p.subsSize()]);
        });

        int[] steps = {5, 10, 15, 30};
        TextView st = new TextView(this);
        st.setText(p.seekStep() + " с");
        addSetting(l, "Перемотка ◀ ▶", st, v -> {
            int i = 0;
            for (int k = 0; k < steps.length; k++) if (steps[k] == p.seekStep()) i = k;
            p.seekStep(steps[(i + 1) % steps.length]);
            st.setText(p.seekStep() + " с");
        });

        TextView srv = new TextView(this);
        srv.setText(p.server().replace("http://", ""));
        addSetting(l, "Адреса Хати", srv, v -> openConnect());

        TextView ver = new TextView(this);
        String avail = Updater.availableName(this);
        ver.setText(Updater.currentName(this) + (avail != null ? "  →  є " + avail : ""));
        addSetting(l, "Версія (OK — перевірити оновлення)", ver, v -> Updater.checkAndPrompt(this, true));

        TextView help = Ui.text(this, "Пульт у плеєрі:  OK — пауза  ·  ◀ ▶ — перемотка (утримуйте, щоб швидше)  ·  "
                + "▲ — інфо  ·  ▼ або Menu — субтитри, звук, якість  ·  0–9 — перейти на 0–90 %  ·  Back — вийти\n"
                + "Постери, описи й теки налаштовуються на сайті кінотеатру.\n\n"
                + "Описи фільмів і серіалів: TMDB, аніме: AniList. This product uses the TMDB API but is not endorsed or certified by TMDB.", 13, Ui.pal.mute);
        help.setLineSpacing(0, 1.25f);
        l.addView(help, Ui.lin(-1, -2, 0, Ui.u(14), 0, 0));
        return sv;
    }

    private void addSetting(LinearLayout l, String name, TextView value, View.OnClickListener click) {
        l.addView(Ui.settingRow(this, name, value, click), Ui.lin(-1, -2, 0, 0, 0, Ui.u(8)));
    }
}
