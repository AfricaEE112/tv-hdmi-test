package ua.vidbox.tv;

import android.app.Activity;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Сторінка тайтлу аніме: обкладинка, опис з AniList, «Продовжити» і всі серії. */
public class AnimeActivity extends Activity {

    private String sid;
    private boolean paused;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        sid = getIntent().getStringExtra("sid");
        TextView wait = Ui.text(this, "Завантажую…", 18, Ui.pal.mute);
        wait.setGravity(Gravity.CENTER);
        setContentView(wait);
        load();
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paused) {      // повернулись із плеєра — оновити «переглянуто» і «продовжити»
            paused = false;
            load();
        }
    }

    private void load() {
        App.bg(this, () -> App.app.api.animeTitle(sid), this::show, e -> {
            TextView t = Ui.text(this, "Не вдалося завантажити тайтл: " + e.getMessage(), 18, Ui.pal.mute);
            t.setGravity(Gravity.CENTER);
            setContentView(t);
        });
    }

    private void show(AnimeTitle t) {
        App.app.remember(t.eps);
        LinearLayout page = Ui.vbox(this);
        // сторінка обрізає прокручуваний вміст, інакше ряди заїжджають на верх

        LinearLayout head = Ui.hbox(this);
        head.setPadding(Ui.u(52), Ui.u(26), Ui.u(52), Ui.u(6));
        Ui.noClip(head);
        FrameLayout cover = new FrameLayout(this);
        cover.setBackground(Ui.round(Ui.placeholder(Math.abs(t.sid.hashCode()) % 360), 12));
        cover.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.addView(img, new FrameLayout.LayoutParams(-1, -1));
        head.addView(cover, Ui.lin(Ui.u(140), Ui.u(204)));
        App.app.img.load(img, t.cover, Ui.u(140), Ui.u(204));

        LinearLayout info = Ui.vbox(this);
        Ui.noClip(info);
        info.setPadding(Ui.u(26), 0, 0, 0);
        TextView title = Ui.title(this, t.title, 30);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);
        if (!t.alt.isEmpty()) {
            TextView alt = Ui.text(this, TextUtils.join("  ·  ", t.alt), 14, Ui.pal.mute);
            Ui.oneLine(alt);
            info.addView(alt, Ui.lin(-1, -2, 0, Ui.u(6), 0, 0));
        }
        StringBuilder m = new StringBuilder();
        if (t.year > 0) m.append(t.year).append("  ·  ");
        if (!t.format.isEmpty()) m.append(AnimeTitle.formatName(t.format)).append("  ·  ");
        m.append(Ui.eps(t.n));
        if (t.episodes > 0 && t.episodes != t.n) m.append(" з ").append(t.episodes);
        if (t.score > 0) m.append("  ·  ★ ").append(t.score);
        if (t.watched > 0) m.append("  ·  переглянуто ").append(t.watched);
        if (t.ai > 0) m.append("  ·  субтитри ШІ: ").append(t.ai);
        TextView meta = Ui.monoText(this, m.toString(), 13, Ui.pal.acc2);
        info.addView(meta, Ui.lin(-1, -2, 0, Ui.u(10), 0, 0));
        if (!t.genres.isEmpty()) {
            TextView g = Ui.text(this, TextUtils.join(" · ", t.genres), 13, Ui.pal.mute);
            Ui.oneLine(g);
            info.addView(g, Ui.lin(-1, -2, 0, Ui.u(6), 0, 0));
        }
        if (!t.desc.isEmpty()) {
            TextView d = Ui.text(this, android.text.Html.fromHtml(t.desc).toString().trim(), 13, Ui.pal.mute);
            d.setMaxLines(3);
            d.setEllipsize(TextUtils.TruncateAt.END);
            d.setLineSpacing(0, 1.15f);
            info.addView(d, Ui.lin(-1, -2, 0, Ui.u(8), 0, 0));
        }
        LinearLayout btns = Ui.hbox(this);
        Ui.noClip(btns);
        Video cont = t.contId.isEmpty() ? null : App.app.video(t.contId);
        TextView play;
        if (cont != null) {
            String label = "▶  " + (t.watched == 0 && cont.pos < 15 ? "Дивитися з серії " : "Продовжити: серія ") + t.contEp
                    + (cont.resumable(true) ? " з " + Ui.dur(cont.pos) : "");
            play = Ui.button(this, label, v -> Nav.play(this, t.eps, cont, false));
        } else if (!t.eps.isEmpty()) {
            play = Ui.button(this, "▶  Дивитися з першої серії", v -> Nav.play(this, t.eps, t.eps.get(0), false));
        } else {
            play = null;
        }
        if (play != null) btns.addView(play);
        info.addView(btns, Ui.lin(-1, -2, 0, Ui.u(14), 0, 0));
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(head);

        page.addView(Cards.header(this, "Серії", Ui.eps(t.eps.size()) + " · Menu — з початку, оцінка"));
        List<Cards.Item> items = new ArrayList<>();
        int focusAt = 0;
        for (int i = 0; i < t.eps.size(); i++) {
            Video v = t.eps.get(i);
            Cards.Item it = Nav.video(this, v, t.eps, null);
            it.sub = v.dur > 0 ? Ui.dur(v.dur) : "";
            it.badge = v.resumable(true) ? "ще " + Ui.dur(v.dur - v.pos) : "";
            items.add(it);
            if (v.id.equals(t.contId)) focusAt = i;
        }
        Cards.TvRecycler grid = Cards.grid(this, items, 200, 4);
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        if (play != null) {
            play.post(play::requestFocus);
        } else {
            final int at = focusAt;
            grid.post(() -> {
                grid.scrollToPosition(at);
                View f = grid.getLayoutManager().findViewByPosition(at);
                if (f != null) f.requestFocus();
            });
        }
    }
}
