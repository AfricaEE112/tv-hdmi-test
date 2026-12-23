package ua.vidbox.tv;

import android.app.Activity;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Сторінка фільму, серіалу чи аніме: опис, «Продовжити», сезони й серії. */
public class TitleActivity extends Activity {

    private String id;
    private Title t;
    private boolean paused;
    /** Відкритий сезон; null — той, на якому зупинились. */
    private Integer season;
    private TextView desc;
    private LinearLayout btns;
    private FrameLayout epsBox;
    private final List<TextView> chips = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        id = getIntent().getStringExtra("id");
        message("Завантажую…");
        load(null);
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paused) {      // повернулись із плеєра: оновити «продовжити» й позначки
            paused = false;
            season = null;
            load(null);
        }
    }

    private void message(String s) {
        TextView m = Ui.text(this, s, 18, Ui.pal.mute);
        m.setGravity(Gravity.CENTER);
        setContentView(m);
    }

    /** focusEp — серія, на якій лишити фокус; null — кнопка «Дивитися». */
    private void load(String focusEp) {
        App.bg(this, () -> {
            App.awaitPings();
            return App.app.api.title(id);
        }, x -> {
            t = x;
            show(focusEp);
        }, e -> {
            if (t == null) message("Не вдалося відкрити: " + e.getMessage());
        });
    }

    private void show(String focusEp) {
        FrameLayout root = new FrameLayout(this);
        root.addView(backdrop(), new FrameLayout.LayoutParams(-1, -1));
        LinearLayout page = Ui.vbox(this);
        Ui.noClip(page);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = Ui.hbox(this);
        head.setPadding(Ui.u(52), Ui.u(26), Ui.u(52), 0);
        Ui.noClip(head);
        FrameLayout cover = new FrameLayout(this);
        cover.setBackground(Ui.round(Ui.placeholder(t.hue()), 12));
        cover.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.addView(img, new FrameLayout.LayoutParams(-1, -1));
        int cw = Ui.u(t.film() ? 220 : 160), ch = cw * 3 / 2;
        head.addView(cover, Ui.lin(cw, ch));
        App.app.img.load(img, t.poster > 0 ? t.posterUrl() : t.thumbUrl(), cw, ch);

        LinearLayout info = Ui.vbox(this);
        Ui.noClip(info);
        info.setPadding(Ui.u(28), 0, 0, 0);
        TextView title = Ui.title(this, t.title, t.film() ? 36 : 30);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);
        if (!t.orig.isEmpty() && !t.orig.equals(t.title)) {
            TextView o = Ui.text(this, t.orig, 14, Ui.pal.mute);
            Ui.oneLine(o);
            info.addView(o, Ui.lin(-1, -2, 0, Ui.u(6), 0, 0));
        }
        TextView facts = Ui.text(this, t.facts(), 14, Ui.pal.acc2);
        Ui.oneLine(facts);
        info.addView(facts, Ui.lin(-1, -2, 0, Ui.u(10), 0, 0));
        desc = Ui.text(this, t.desc, 15, Ui.pal.fg);
        desc.setLineSpacing(0, 1.2f);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        // висота стала: опис серії в тому ж місці не зсуває кнопки
        desc.setMaxLines(t.film() ? 7 : 4);
        if (!t.film()) desc.setMinLines(4);
        info.addView(desc, Ui.lin(Ui.u(620), -2, 0, Ui.u(10), 0, 0));

        btns = Ui.hbox(this);
        Ui.noClip(btns);
        TextView play = Ui.button(this, playLabel(), v -> Nav.play(this, t.playId(), false));
        btns.addView(play, Ui.lin(-2, -2, 0, 0, Ui.u(12), 0));
        if (t.film() && t.started()) btns.addView(Ui.button(this, "Спочатку", v -> Nav.play(this, t.vid, true)), Ui.lin(-2, -2, 0, 0, Ui.u(12), 0));
        if (t.files.size() > 1) btns.addView(Ui.button(this, "Версії: " + t.files.size(), v -> versions()), Ui.lin(-2, -2, 0, 0, Ui.u(12), 0));
        btns.addView(Ui.button(this, t.done ? "✓  Переглянуто" : "Позначити переглянутим", v -> toggleSeen()));
        info.addView(btns, Ui.lin(-1, -2, 0, Ui.u(14), 0, 0));
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(head);

        if (t.film()) {
            if (!t.by.isEmpty()) credit(page, "Режисер", t.by);
            if (!t.cast.isEmpty()) credit(page, "У ролях", t.cast.subList(0, Math.min(8, t.cast.size())));
        } else {
            seasons(page);
        }
        setContentView(root);
        play.post(() -> {
            View grid = epsBox == null ? null : epsBox.getChildAt(0);
            if (focusEp == null || grid == null || !Cards.focus((Cards.TvRecycler) grid, focusEp)) play.requestFocus();
        });
    }

    private String playLabel() {
        if (!t.started()) return "▶  Дивитися";
        if (t.film()) return "▶  Продовжити з " + Ui.dur(t.pos);
        return "▶  " + (t.cont.pos > 5 ? "Продовжити: " : "Далі: ") + t.cont.label();
    }

    /** Тло на весь екран, притемнене так, щоб текст ліворуч і серії внизу читались. */
    private View backdrop() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Ui.pal.bg);
        if (t.back == 0) return f;
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(img, Ui.frame(-1, -1, Gravity.CENTER));
        View dim = new View(this);
        dim.setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, 0.95f, 0.8f, 0.45f));
        f.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        View low = new View(this);
        low.setBackground(Ui.fade(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, 0f, 0.35f, 1f));
        f.addView(low, new FrameLayout.LayoutParams(-1, -1));
        App.app.img.load(img, t.wideUrl(), Ui.u(960), Ui.u(540));
        return f;
    }

    private void credit(LinearLayout page, String name, List<String> who) {
        LinearLayout l = Ui.hbox(this);
        l.setPadding(Ui.u(52), Ui.u(20), Ui.u(52), 0);
        l.addView(Ui.text(this, name, 14, Ui.pal.mute), Ui.lin(Ui.u(90), -2));
        TextView v = Ui.text(this, TextUtils.join(", ", who), 14, Ui.pal.fg);
        v.setMaxLines(2);
        v.setLineSpacing(0, 1.2f);
        v.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(l);
    }

    private void versions() {
        String[] names = new String[t.files.size()];
        for (int i = 0; i < names.length; i++) {
            FileInfo f = t.files.get(i);
            names[i] = (f.res.isEmpty() ? "" : f.res + "  ·  ") + Ui.size(f.size) + "\n" + f.file;
        }
        Nav.dialog(this).setTitle("Яку версію дивитися").setItems(names, (d, w) -> Nav.play(this, t.files.get(w).id, false)).show();
    }

    private void toggleSeen() {
        Runnable go = () -> Nav.seen(this, t.videoIds(), !t.done, () -> load(null));
        if (t.film()) {
            go.run();
            return;
        }
        Nav.dialog(this).setTitle(t.title)
                .setMessage(t.done ? "Зняти позначку з усіх серій?" : "Позначити переглянутими всі серії?")
                .setPositiveButton(t.done ? "Зняти" : "Позначити", (d, w) -> go.run())
                .setNegativeButton("Скасувати", null).show();
    }

    // ── сезони й серії ──
    private void seasons(LinearLayout page) {
        chips.clear();
        if (t.list.isEmpty()) return;
        int at = 0;
        for (int i = 0; i < t.list.size(); i++) {
            if (season != null) {
                if (t.list.get(i).n == season) at = i;
            } else if (t.cont != null) {
                for (Ep e : t.list.get(i).eps) if (e.id.equals(t.cont.id)) at = i;
            }
        }
        if (t.list.size() > 1) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setFocusable(false);
            Ui.noClip(hs);
            LinearLayout l = Ui.hbox(this);
            Ui.noClip(l);
            l.setPadding(Ui.u(52), Ui.u(16), Ui.u(52), 0);
            for (int i = 0; i < t.list.size(); i++) {
                final int idx = i;
                TextView c = Ui.button(this, t.list.get(i).name, v -> openSeason(idx));
                chips.add(c);
                l.addView(c, Ui.lin(-2, -2, 0, 0, Ui.u(8), 0));
            }
            hs.addView(l);
            page.addView(hs);
        } else {
            page.addView(Cards.header(this, t.list.get(0).name, Ui.eps(t.n)));
        }
        epsBox = new FrameLayout(this);
        Ui.noClip(epsBox);
        page.addView(epsBox, Ui.lin(-1, -2));
        openSeason(at);
    }

    /** Вниз — на вибраний сезон і на серію, де зупинились, а не на те, що випадково опинилось нижче. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        View f = getCurrentFocus();
        if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && e.getAction() == KeyEvent.ACTION_DOWN && f != null && epsBox != null) {
            boolean onButtons = f.getParent() == btns;
            if (onButtons && !chips.isEmpty()) {
                for (int i = 0; i < chips.size(); i++) if (t.list.get(i).n == season) chips.get(i).requestFocus();
                return true;
            }
            if (onButtons || f instanceof TextView && chips.contains(f)) {
                Cards.TvRecycler row = (Cards.TvRecycler) epsBox.getChildAt(0);
                if (t.cont == null || !Cards.focus(row, t.cont.id)) Cards.focus(row, ((Cards.Adapter) row.getAdapter()).items.get(0).id);
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void openSeason(int idx) {
        Season s = t.list.get(idx);
        season = s.n;
        for (int i = 0; i < chips.size(); i++) Ui.chosen(chips.get(i), i == idx);
        List<Cards.Item> items = new ArrayList<>();
        int at = 0;
        for (int i = 0; i < s.eps.size(); i++) {
            Ep e = s.eps.get(i);
            Cards.Item it = new Cards.Item();
            it.id = e.id;
            it.title = e.n < 0 ? (e.title.isEmpty() ? "Серія" : e.title) : e.title.isEmpty() ? "Серія " + e.n : e.n + ". " + e.title;
            boolean mid = e.pos > 5 && !e.done && e.dur > 0;
            it.sub = mid ? "ще " + Ui.len(e.dur - e.pos) : Ui.len(e.dur);
            it.progress = mid ? (float) (e.pos / e.dur) : 0;
            it.done = e.done;
            it.image = e.still.isEmpty() ? Ep.thumbUrl(e.id, e.thumb) : "/still/" + t.id + "/" + e.still;
            it.hue = t.hue();
            it.click = () -> Nav.play(this, e.id, false);
            it.menu = () -> epMenu(e, it.title);
            it.focus = () -> desc.setText(e.desc.isEmpty() ? t.desc : e.desc);
            items.add(it);
            if (t.cont != null && e.id.equals(t.cont.id)) at = i;
        }
        Cards.TvRecycler row = Cards.row(this, items, 176);
        row.scrollToPosition(at);
        epsBox.removeAllViews();
        epsBox.addView(row);
    }

    private void epMenu(Ep e, String name) {
        Nav.dialog(this).setTitle(name).setItems(new String[]{e.pos > 5 ? "Продовжити з " + Ui.dur(e.pos) : "Дивитися", "Спочатку",
                e.done ? "Зняти позначку «переглянуто»" : "Позначити переглянутою"}, (d, w) -> {
            if (w == 2) Nav.seen(this, e.id, !e.done, () -> load(e.id));
            else Nav.play(this, e.id, w == 1);
        }).show();
    }
}
