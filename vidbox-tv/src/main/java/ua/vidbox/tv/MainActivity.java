package ua.vidbox.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** Головний екран: вкладки вгорі (Головна, Аніме, Бібліотека, Пошук, Налаштування) і вміст під ними. */
public class MainActivity extends Activity {

    private static final String[] TABS = {"Головна", "Аніме", "Бібліотека", "Пошук", "Налаштування"};

    private FrameLayout content;
    private final List<TextView> tabs = new ArrayList<>();
    private int tab = 0;
    private TextView clock;

    private Library lib;
    private Week week;
    private List<AnimeTitle> anime = new ArrayList<>();
    private boolean loading, loadedOnce, needReload;
    private final View[] pages = new View[TABS.length];

    // герой на головній
    private ImageView heroImg;
    private TextView heroTitle, heroMeta, heroDesc;
    private Runnable heroPending;
    private ScrollView homeScroll;
    private boolean quiet;      // фокус переносимо самі — вкладки не перемикати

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
        if (needsPassword()) {
            showLock();
        } else {
            build();
            load();
        }
        Updater.checkAndPrompt(this, false);
        Updater.showWhatsNewIfUpdated(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Ui.init(this);
        if (needsPassword()) {
            showLock();
            return;
        }
        build();
        load();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // повернулись до апки після «Додому» чи вимкнення ТВ — знову пароль
        if (needsPassword() && !lockShown) showLock();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (lockShown) return;
        if (needReload) {
            needReload = false;
            load();
        }
        tickClock();
    }

    @Override
    protected void onPause() {
        super.onPause();
        needReload = loadedOnce;     // повернулись із плеєра — «Продовжити» могло змінитись
    }

    // ── пароль при кожному запуску ──
    private boolean lockShown;

    private boolean needsPassword() {
        return App.app.prefs.auth() && App.app.prefs.token().isEmpty();
    }

    private void showLock() {
        lockShown = true;
        loading = false;
        lib = null;
        for (int i = 0; i < pages.length; i++) pages[i] = null;
        FrameLayout root = new FrameLayout(this);
        LinearLayout col = Ui.vbox(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(col, Ui.frame(Ui.u(460), -2, Gravity.CENTER));

        TextView logo = Ui.title(this, "▶_ VidBox", 40);
        logo.setTextColor(Ui.pal.acc);
        col.addView(logo);
        TextView hint = Ui.text(this, "Введіть пароль VidBox", 18, Ui.pal.fg);
        col.addView(hint, Ui.lin(-2, -2, 0, Ui.u(18), 0, 0));
        TextView where = Ui.monoText(this, App.app.prefs.server().replace("http://", ""), 13, Ui.pal.mute);
        col.addView(where, Ui.lin(-2, -2, 0, Ui.u(6), 0, Ui.u(22)));

        EditText pw = new EditText(this);
        pw.setSingleLine(true);
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setImeOptions(EditorInfo.IME_ACTION_GO);
        pw.setHint("Пароль  (OK — клавіатура)");
        pw.setTextColor(Ui.pal.fg);
        pw.setHintTextColor(Ui.alpha(Ui.pal.mute, 0.7f));
        pw.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.u(18));
        pw.setGravity(Gravity.CENTER);
        pw.setPadding(Ui.u(18), Ui.u(12), Ui.u(18), Ui.u(12));
        pw.setBackground(Ui.states(Ui.outline(Ui.pal.bg3, Ui.pal.acc, 2, 12), Ui.outline(Ui.pal.bg2, Ui.pal.line, 1, 12)));
        col.addView(pw, Ui.lin(-1, -2));

        TextView status = Ui.text(this, "", 14, Ui.pal.mute);
        status.setGravity(Gravity.CENTER);
        col.addView(status, Ui.lin(-1, -2, 0, Ui.u(12), 0, 0));

        LinearLayout btns = Ui.hbox(this);
        btns.setGravity(Gravity.CENTER);
        Ui.noClip(btns);
        boolean[] busy = {false};
        Runnable submit = () -> {
            String p = pw.getText().toString();
            if (busy[0] || p.isEmpty()) return;
            busy[0] = true;
            status.setTextColor(Ui.pal.mute);
            status.setText("Перевіряю…");
            String base = App.app.prefs.server();
            App.bg(this, () -> Api.login(base, p), tok -> {
                busy[0] = false;
                if (tok.isEmpty()) {          // на ПК пароль вимкнули — більше не питаємо
                    App.app.prefs.auth(false);
                }
                App.app.prefs.token(tok);
                App.app.locked = false;
                lockShown = false;
                loadedOnce = false;
                InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (im != null) im.hideSoftInputFromWindow(pw.getWindowToken(), 0);
                build();
                load();
            }, err -> {
                busy[0] = false;
                pw.setText("");
                status.setTextColor(0xFFFF7A6B);
                status.setText(err.getMessage() == null ? "Не вдалося увійти" : err.getMessage());
                pw.requestFocus();
            });
        };
        pw.setOnEditorActionListener((v, id, e) -> {
            boolean enter = e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (enter && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (id == EditorInfo.IME_ACTION_GO || id == EditorInfo.IME_ACTION_DONE || enter) {
                submit.run();
                return true;
            }
            return false;
        });
        btns.addView(Ui.button(this, "Увійти", v -> submit.run()), Ui.lin(-2, -2, 0, Ui.u(14), Ui.u(12), 0));
        btns.addView(Ui.button(this, "Інший сервер", v -> openConnect()), Ui.lin(-2, -2, 0, Ui.u(14), 0, 0));
        col.addView(btns);

        setContentView(root);
        pw.post(pw::requestFocus);
    }

    // ── каркас ──
    private void build() {
        FrameLayout root = new FrameLayout(this);
        LinearLayout col = Ui.vbox(this);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = Ui.hbox(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.u(44), Ui.u(14), Ui.u(44), Ui.u(6));
        Ui.noClip(bar);
        TextView logo = Ui.title(this, "▶_", 22);
        logo.setTextColor(Ui.pal.acc);
        bar.addView(logo, Ui.lin(-2, -2, 0, 0, Ui.u(6), 0));
        TextView name = Ui.title(this, "VidBox", 22);
        bar.addView(name, Ui.lin(-2, -2, 0, 0, Ui.u(26), 0));
        tabs.clear();
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, TABS[i], 16, Ui.pal.mute);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setPadding(Ui.u(14), Ui.u(7), Ui.u(14), Ui.u(7));
            t.setFocusable(true);
            t.setClickable(true);
            t.setBackground(Ui.states(Ui.round(Ui.pal.acc, 16), Ui.round(0, 16)));
            t.setOnFocusChangeListener((v, has) -> {
                if (quiet) return;
                if (has && tab != idx) show(idx);
                if (has && idx == 0 && homeScroll != null) homeScroll.smoothScrollTo(0, 0);
            });
            t.setOnClickListener(v -> focusContent());
            tabs.add(t);
            bar.addView(t, Ui.lin(-2, -2, 0, 0, Ui.u(4), 0));
        }
        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        clock = Ui.monoText(this, "", 15, Ui.pal.mute);
        bar.addView(clock);
        col.addView(bar, Ui.lin(-1, -2));

        content = new FrameLayout(this);
        col.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        for (int i = 0; i < pages.length; i++) pages[i] = null;
        styleTabs(-1);
        message("Завантажую бібліотеку…", false);
    }

    /** Поточна вкладка підсвічена ледь, вкладка у фокусі — кольором теми. */
    private void styleTabs(int ignored) {
        for (int i = 0; i < tabs.size(); i++) {
            TextView t = tabs.get(i);
            int normal = i == tab ? Ui.pal.fg : Ui.pal.mute;
            t.setTextColor(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_focused}, {}}, new int[]{Ui.pal.on, normal}));
            t.setBackground(Ui.states(Ui.round(Ui.pal.acc, 16), Ui.round(i == tab ? Ui.alpha(Ui.pal.fg, 0.09f) : 0, 16)));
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
        LinearLayout l = Ui.vbox(this);
        l.setGravity(Gravity.CENTER);
        TextView t = Ui.text(this, text, 18, Ui.pal.mute);
        t.setGravity(Gravity.CENTER);
        l.addView(t, Ui.lin(Ui.u(700), -2));
        if (withButtons) {
            LinearLayout btns = Ui.hbox(this);
            btns.setGravity(Gravity.CENTER);
            TextView again = Ui.button(this, "Спробувати ще", v -> load());
            btns.addView(again, Ui.lin(-2, -2, 0, Ui.u(24), Ui.u(14), 0));
            btns.addView(Ui.button(this, "Інший сервер", v -> openConnect()), Ui.lin(-2, -2, 0, Ui.u(24), 0, 0));
            l.addView(btns);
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
            Library l = App.app.api.library();
            Week w = null;
            try {
                w = App.app.api.week();
            } catch (Exception ignored) {
            }
            List<AnimeTitle> a = new ArrayList<>();
            try {
                a = App.app.api.anime();
            } catch (Exception ignored) {
            }
            return new Object[]{l, w, a};
        }, r -> {
            loading = false;
            Library l = (Library) r[0];
            String theme = l.theme == null ? "arch" : l.theme;
            String hataTheme = l.hataTheme == null ? "" : l.hataTheme;
            boolean themeChanged = !theme.equals(App.app.prefs.theme())
                    || !hataTheme.equals(App.app.prefs.raw().getString("hata_theme", ""));
            App.app.prefs.theme(theme);
            App.app.prefs.raw().edit().putString("hata_theme", hataTheme).apply();
            lib = l;
            App.app.lib = l;
            App.app.remember(l.videos);
            week = (Week) r[1];
            //noinspection unchecked
            anime = (List<AnimeTitle>) r[2];
            if (themeChanged && Ui.Pal.byId(theme, hataTheme) != Ui.pal) {
                recreate();      // тема на ПК змінилась — перемальовуємо в нових кольорах
                return;
            }
            boolean first = !loadedOnce;
            loadedOnce = true;
            int ft = focusedTab();
            boolean inContent = ft < 0 && content.findFocus() != null;
            if (first) {
                for (int i = 0; i < pages.length; i++) pages[i] = null;
            } else {
                // повернулись із плеєра чи тайтлу: оновлюємо «Продовжити» й аніме, решту не чіпаємо
                pages[0] = null;
                pages[1] = null;
                pages[4] = null;
            }
            if (first || tab == 0 || tab == 1 || tab == 4) {
                show(tab);
                if (first || inContent) focusContent();
                else if (ft >= 0) tabs.get(ft).requestFocus();
                else tabs.get(tab).requestFocus();
            }
        }, e -> {
            loading = false;
            if (e instanceof Api.AuthException) {
                App.app.prefs.token("");
                App.app.prefs.auth(true);
                showLock();
                return;
            }
            if (lib == null) message("Не вдалося з'єднатися з VidBox (" + App.app.prefs.server() + ").\n" + e.getMessage()
                    + "\nПеревірте, що Хата увімкнена.", true);
        });
    }

    // ── вкладки ──
    private void show(int idx) {
        tab = idx;
        styleTabs(focusedTab());
        if (lib == null) return;
        View p = pages[idx];
        if (p == null) {
            switch (idx) {
                case 0: p = homePage(); break;
                case 1: p = animePage(); break;
                case 2: p = libraryPage(); break;
                case 3: p = searchPage(); break;
                default: p = settingsPage(); break;
            }
            pages[idx] = p;
        }
        if (content.findFocus() != null && idx < tabs.size()) {
            // інакше Android сам віддасть фокус першій вкладці й перемкне на «Головну»
            quiet = true;
            tabs.get(idx).requestFocus();
            quiet = false;
        }
        content.removeAllViews();
        if (p.getParent() != null) ((ViewGroup) p.getParent()).removeView(p);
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
        if (lockShown) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) finish();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
            int ft = focusedTab();
            if (ft < 0 && !tabs.isEmpty() && lib != null) {           // з вмісту — на вкладку
                tabs.get(tab).requestFocus();
                return true;
            }
            if (ft > 0) {                                            // з іншої вкладки — на головну
                tabs.get(0).requestFocus();
                return true;
            }
            finish();
            return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) return true;
        return super.dispatchKeyEvent(e);
    }

    // ── Головна ──
    private View homePage() {
        LinearLayout page = Ui.vbox(this);
        // сторінка обрізає прокручуваний вміст, інакше ряди заїжджають на верх

        FrameLayout hero = new FrameLayout(this);
        heroImg = new ImageView(this);
        heroImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(heroImg, Ui.frame(Ui.u(560), -1, Gravity.END));
        View fade = new View(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Ui.pal.bg, Ui.alpha(Ui.pal.bg, 0.85f), Ui.alpha(Ui.pal.bg, 0.0f)});
        fade.setBackground(g);
        hero.addView(fade, Ui.frame(Ui.u(560), -1, Gravity.END));
        View fadeDown = new View(this);
        fadeDown.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.alpha(Ui.pal.bg, 0f), Ui.pal.bg}));
        hero.addView(fadeDown, Ui.frame(-1, Ui.u(40), Gravity.BOTTOM));
        LinearLayout info = Ui.vbox(this);
        info.setPadding(Ui.u(52), Ui.u(12), 0, 0);
        heroTitle = Ui.title(this, "", 30);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(heroTitle, Ui.lin(Ui.u(560), -2));
        heroMeta = Ui.monoText(this, "", 13, Ui.pal.acc2);
        info.addView(heroMeta, Ui.lin(Ui.u(560), -2, 0, Ui.u(10), 0, 0));
        heroDesc = Ui.text(this, "", 14, Ui.pal.mute);
        heroDesc.setMaxLines(3);
        heroDesc.setLineSpacing(0, 1.15f);
        heroDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(heroDesc, Ui.lin(Ui.u(500), -2, 0, Ui.u(10), 0, 0));
        hero.addView(info, Ui.frame(-1, -1, Gravity.START));
        page.addView(hero, Ui.lin(-1, Ui.u(170)));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        homeScroll = sv;
        LinearLayout rows = Ui.vbox(this);
        Ui.noClip(rows);
        rows.setPadding(0, 0, 0, Ui.u(60));
        sv.addView(rows);
        page.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        Map<String, Video> byId = new HashMap<>();
        for (Video v : lib.videos) byId.put(v.id, v);

        // Продовжити перегляд
        List<Video> cont = new ArrayList<>();
        for (Video v : lib.videos) if (v.resumable(lib.resume)) cont.add(v);
        Collections.sort(cont, (a, b) -> Double.compare(b.posAt, a.posAt));
        addVideoRow(rows, "Продовжити перегляд", "", cut(cont, 20));

        // Аніме, яке дивишся
        List<AnimeTitle> watching = new ArrayList<>();
        for (AnimeTitle t : anime) if (t.lastAt > 0 && t.watched < t.n && !t.contId.isEmpty()) watching.add(t);
        Collections.sort(watching, (a, b) -> Double.compare(b.lastAt, a.lastAt));
        if (!watching.isEmpty()) {
            List<Cards.Item> items = new ArrayList<>();
            for (AnimeTitle t : cut(watching, 20)) items.add(Nav.anime(this, t, () -> hero(t)));
            for (int i = 0; i < items.size(); i++) {
                AnimeTitle t = watching.get(i);
                items.get(i).click = () -> Nav.playAnimeCont(this, t);
                items.get(i).menu = () -> Nav.openAnime(this, t.sid);
            }
            rows.addView(Cards.header(this, "Аніме: наступна серія", "OK — дивитися, Menu — тайтл"));
            rows.addView(Cards.row(this, items, 118));
        }

        // Підбірка тижня
        if (week != null) {
            for (Week.Section s : week.sections) {
                List<Video> vs = new ArrayList<>();
                for (String id : s.ids) {
                    Video v = byId.get(id);
                    if (v != null) vs.add(v);
                }
                addVideoRow(rows, s.title, s.sub, vs);
            }
        }

        List<Video> recent = new ArrayList<>(lib.videos);
        Collections.sort(recent, (a, b) -> Double.compare(b.added, a.added));
        addVideoRow(rows, "Нещодавно додані", "", cut(recent, 24));

        List<Video> best = new ArrayList<>(lib.videos);
        Collections.sort(best, (a, b) -> Double.compare(b.score, a.score));
        addVideoRow(rows, "Найкраще за рейтингом", "", cut(best, 24));

        if (rows.getChildCount() == 0) {
            TextView t = Ui.text(this, "Бібліотека порожня. Додайте папки з відео в налаштуваннях VidBox на Хаті.", 17, Ui.pal.mute);
            t.setPadding(Ui.u(52), Ui.u(30), Ui.u(52), 0);
            rows.addView(t);
        }
        // герой на старті — перше, що є
        if (!cont.isEmpty()) hero(cont.get(0));
        else if (!watching.isEmpty()) hero(watching.get(0));
        else if (!recent.isEmpty()) hero(recent.get(0));
        return page;
    }

    private void addVideoRow(LinearLayout rows, String title, String sub, List<Video> vs) {
        if (vs.isEmpty()) return;
        List<Cards.Item> items = new ArrayList<>();
        for (Video v : vs) items.add(Nav.video(this, v, vs, () -> hero(v)));
        rows.addView(Cards.header(this, title, sub));
        rows.addView(Cards.row(this, items, 196));
    }

    private static <T> List<T> cut(List<T> l, int n) {
        return l.size() > n ? new ArrayList<>(l.subList(0, n)) : l;
    }

    private void hero(Object o) {
        if (heroTitle == null) return;
        if (heroPending != null) heroTitle.removeCallbacks(heroPending);
        heroPending = () -> {
            if (o instanceof Video) {
                Video v = (Video) o;
                heroTitle.setText(v.title);
                StringBuilder m = new StringBuilder();
                if (v.dur > 0) m.append(Ui.dur(v.dur));
                if (!v.res().isEmpty()) m.append("  ·  ").append(v.res());
                if (v.score > 0) m.append("  ·  ★ ").append(Math.round(v.score));
                if (v.views > 0) m.append("  ·  переглядів ").append(v.views);
                heroMeta.setText(m.toString());
                String d = v.shortFolder();
                if (v.resumable(true)) d = "Зупинились на " + Ui.dur(v.pos) + " з " + Ui.dur(v.dur) + (d.isEmpty() ? "" : "\n" + d);
                heroDesc.setText(d);
                int n = lib != null ? lib.spriteN : 20;
                String img = v.sprite > 0 ? App.app.api.frameUrl(v, n / 3) : v.thumb > 0 ? App.app.api.thumbUrl(v) : "";
                App.app.img.load(heroImg, img, Ui.u(560), Ui.u(170));
            } else if (o instanceof AnimeTitle) {
                AnimeTitle t = (AnimeTitle) o;
                heroTitle.setText(t.title);
                StringBuilder m = new StringBuilder(Ui.eps(t.n));
                if (t.watched > 0) m.append("  ·  переглянуто ").append(t.watched);
                if (t.ai > 0) m.append("  ·  субтитри ШІ: ").append(t.ai);
                heroMeta.setText(m.toString());
                heroDesc.setText(t.contEp > 0 ? "Далі: серія " + t.contEp + (t.contPos > 15 ? " з " + Ui.dur(t.contPos) : "") : "");
                App.app.img.load(heroImg, t.cover, Ui.u(560), Ui.u(170));
            }
        };
        heroTitle.postDelayed(heroPending, 90);
    }

    // ── Аніме ──
    private View animePage() {
        LinearLayout page = Ui.vbox(this);
        // сторінка обрізає прокручуваний вміст, інакше ряди заїжджають на верх
        if (anime.isEmpty()) {
            TextView t = Ui.text(this, "Аніме ще немає. Папку з аніме вказують у налаштуваннях VidBox на Хаті.", 17, Ui.pal.mute);
            t.setPadding(Ui.u(52), Ui.u(30), Ui.u(52), 0);
            page.addView(t);
            return page;
        }
        page.addView(Cards.header(this, "Аніме", anime.size() + " тайтлів · Menu — продовжити одразу"));
        List<Cards.Item> items = new ArrayList<>();
        for (AnimeTitle t : anime) items.add(Nav.anime(this, t, null));
        page.addView(Cards.grid(this, items, 126, 6), new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }

    // ── Бібліотека ──
    private static final String[][] SORTS = {
            {"added", "Спершу нові"}, {"score", "За рейтингом"}, {"name", "За назвою"}, {"last", "Нещодавно переглянуті"},
            {"views", "Найчастіше дивляться"}, {"dur", "Спершу довгі"}, {"size", "Спершу великі"}, {"random", "Випадково"},
    };

    private View libraryPage() {
        LinearLayout page = Ui.vbox(this);
        // сторінка обрізає прокручуваний вміст, інакше ряди заїжджають на верх
        LinearLayout ctl = Ui.hbox(this);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setPadding(Ui.u(52), Ui.u(10), Ui.u(52), Ui.u(4));
        Ui.noClip(ctl);
        TextView sortBtn = Ui.button(this, "", null);
        TextView folderBtn = Ui.button(this, "", null);
        TextView count = Ui.monoText(this, "", 13, Ui.pal.mute);
        ctl.addView(sortBtn);
        ctl.addView(folderBtn, Ui.lin(-2, -2, Ui.u(12), 0, Ui.u(20), 0));
        ctl.addView(count);
        page.addView(ctl);

        Cards.TvRecycler grid = Cards.grid(this, new ArrayList<>(), 200, 4);
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));

        Runnable refresh = new Runnable() {
            @Override
            public void run() {
                String sort = App.app.prefs.libSort(), folder = App.app.prefs.libFolder();
                if (!folder.isEmpty() && !lib.folders.contains(folder)) folder = "";
                String sortName = SORTS[0][1];
                for (String[] s : SORTS) if (s[0].equals(sort)) sortName = s[1];
                sortBtn.setText("⇅  " + sortName);
                folderBtn.setText("▤  " + (folder.isEmpty() ? "Усі папки" : lastPart(folder)));
                List<Video> vs = new ArrayList<>();
                for (Video v : lib.videos) if (folder.isEmpty() || v.folder.equals(folder) || v.folder.startsWith(folder)) vs.add(v);
                sortVideos(vs, sort);
                count.setText(vs.size() + " відео");
                List<Cards.Item> items = new ArrayList<>();
                for (Video v : vs) items.add(Nav.video(MainActivity.this, v, vs, null));
                ((Cards.Adapter) grid.getAdapter()).set(items);
                grid.scrollToPosition(0);
            }
        };
        sortBtn.setOnClickListener(v -> {
            String[] names = new String[SORTS.length];
            for (int i = 0; i < SORTS.length; i++) names[i] = SORTS[i][1];
            Nav.dialog(this).setTitle("Сортування").setItems(names, (d, w) -> {
                App.app.prefs.libSort(SORTS[w][0]);
                refresh.run();
            }).show();
        });
        folderBtn.setOnClickListener(v -> {
            List<String> names = new ArrayList<>();
            names.add("Усі папки");
            for (String f : lib.folders) names.add(f);
            Nav.dialog(this).setTitle("Папка").setItems(names.toArray(new String[0]), (d, w) -> {
                App.app.prefs.libFolder(w == 0 ? "" : lib.folders.get(w - 1));
                refresh.run();
            }).show();
        });
        refresh.run();
        return page;
    }

    private static String lastPart(String f) {
        f = f.replace('\\', '/');
        while (f.endsWith("/")) f = f.substring(0, f.length() - 1);
        int i = f.lastIndexOf('/');
        return i >= 0 ? f.substring(i + 1) : f;
    }

    private static void sortVideos(List<Video> vs, String sort) {
        Comparator<Video> c;
        switch (sort) {
            case "score": c = (a, b) -> Double.compare(b.score, a.score); break;
            case "name": c = Models.BY_NAME; break;
            case "last": c = (a, b) -> Double.compare(b.last, a.last); break;
            case "views": c = (a, b) -> Integer.compare(b.views, a.views); break;
            case "dur": c = (a, b) -> Double.compare(b.dur, a.dur); break;
            case "size": c = (a, b) -> Long.compare(b.size, a.size); break;
            case "random":
                Collections.shuffle(vs, new Random());
                return;
            default: c = (a, b) -> Double.compare(b.added, a.added); break;
        }
        Collections.sort(vs, (a, b) -> {
            int r = c.compare(a, b);
            return r != 0 ? r : Models.BY_NAME.compare(a, b);
        });
    }

    // ── Пошук ──
    private View searchPage() {
        LinearLayout page = Ui.vbox(this);
        // сторінка обрізає прокручуваний вміст, інакше ряди заїжджають на верх
        EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setHint("Назва відео чи аніме…  (OK — клавіатура)");
        q.setTextColor(Ui.pal.fg);
        q.setHintTextColor(Ui.alpha(Ui.pal.mute, 0.7f));
        q.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.u(18));
        q.setInputType(InputType.TYPE_CLASS_TEXT);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        q.setPadding(Ui.u(18), Ui.u(11), Ui.u(18), Ui.u(11));
        q.setBackground(Ui.states(Ui.outline(Ui.pal.bg3, Ui.pal.acc, 2, 12), Ui.outline(Ui.pal.bg2, Ui.pal.line, 1, 12)));
        page.addView(q, Ui.lin(-1, -2, Ui.u(52), Ui.u(12), Ui.u(52), Ui.u(4)));
        TextView count = Ui.monoText(this, "", 13, Ui.pal.mute);
        count.setPadding(Ui.u(56), Ui.u(6), 0, 0);
        page.addView(count);
        Cards.TvRecycler grid = Cards.grid(this, new ArrayList<>(), 200, 4);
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
                String needle = norm(s.toString());
                List<Cards.Item> items = new ArrayList<>();
                if (needle.length() >= 2) {
                    for (AnimeTitle t : anime) {
                        if (norm(t.title + " " + android.text.TextUtils.join(" ", t.alt)).contains(needle)) {
                            Cards.Item it = Nav.anime(MainActivity.this, t, null);
                            it.poster = false;
                            it.sub = "аніме · " + it.sub;
                            items.add(it);
                        }
                    }
                    List<Video> vs = new ArrayList<>();
                    for (Video v : lib.videos) {
                        if (norm(v.title + " " + v.file + " " + v.shortFolder()).contains(needle)) vs.add(v);
                    }
                    Collections.sort(vs, (x, y) -> Double.compare(y.score, x.score));
                    for (Video v : vs) items.add(Nav.video(MainActivity.this, v, vs, null));
                    count.setText(items.isEmpty() ? "Нічого не знайдено" : "Знайдено: " + items.size());
                } else {
                    count.setText("");
                }
                ((Cards.Adapter) grid.getAdapter()).set(items);
            }
        });
        return page;
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replace('ё', 'е').replace('_', ' ').replace('.', ' ');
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

        TextView srv = new TextView(this);
        srv.setText(p.server().replace("http://", ""));
        addSetting(l, "VidBox", srv, v -> openConnect());

        String[][] q = {{"auto", "Авто"}, {"orig", "Оригінал"}, {"1080", "1080p"}, {"720", "720p"}, {"480", "480p"}};
        TextView qv = new TextView(this);
        Runnable qShow = () -> {
            for (String[] x : q) if (x[0].equals(p.quality())) qv.setText(x[1]);
        };
        qShow.run();
        addSetting(l, "Якість відео", qv, v -> {
            String[] names = {"Авто — оригінал, а що телевізор не тягне, Хата перекодує",
                    "Оригінал — завжди сам файл", "1080p — перекодування на Хаті", "720p — перекодування на Хаті",
                    "480p — перекодування на Хаті"};
            Nav.dialog(this).setTitle("Якість відео").setItems(names, (d, w) -> {
                p.quality(q[w][0]);
                qShow.run();
            }).show();
        });

        TextView sv1 = new TextView(this);
        sv1.setText(p.subsOff() ? "Вимкнені" : "Увімкнені (українські — першими)");
        addSetting(l, "Субтитри", sv1, v -> {
            p.subsOff(!p.subsOff());
            sv1.setText(p.subsOff() ? "Вимкнені" : "Увімкнені (українські — першими)");
        });

        String[] sizes = {"Звичайні", "Великі", "Дуже великі"};
        TextView sz = new TextView(this);
        sz.setText(sizes[Math.max(0, Math.min(2, p.subsSize()))]);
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

        TextView rs = new TextView(this);
        rs.setText(lib.videos.size() + " відео");
        addSetting(l, "Пересканувати папки на Хаті", rs, v -> App.bg(this, () -> App.app.api.post("/api/rescan", null),
                ok -> Nav.toast(this, "Хата пересканує папки. Нові відео з'являться за хвилину."),
                e -> Nav.toast(this, "Не вдалося: " + e.getMessage())));

        TextView ver = new TextView(this);
        String avail = Updater.availableName(this);
        ver.setText(Updater.currentName(this) + (avail != null ? "  →  є " + avail : ""));
        addSetting(l, "Версія апки (OK — перевірити оновлення)", ver, v -> Updater.checkAndPrompt(this, true));

        TextView help = Ui.text(this, "Пульт у плеєрі:  OK — пауза  ·  ◀ ▶ — перемотка (утримуйте, щоб швидше)  ·  "
                + "▲ — інфо  ·  ▼ або Menu — субтитри, звук, якість  ·  0–9 — перейти на 0–90 %  ·  Back — вийти", 13, Ui.pal.mute);
        help.setLineSpacing(0, 1.25f);
        l.addView(help, Ui.lin(-1, -2, 0, Ui.u(20), 0, 0));
        return sv;
    }

    private void addSetting(LinearLayout l, String name, TextView value, View.OnClickListener click) {
        l.addView(Ui.settingRow(this, name, value, click), Ui.lin(-1, -2, 0, 0, 0, Ui.u(8)));
    }
}
