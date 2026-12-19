package ua.vidbox.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Картки з даних VidBox і що робити, коли їх натиснули. */
final class Nav {
    private Nav() {
    }

    static AlertDialog.Builder dialog(Activity a) {
        return new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    static Cards.Item video(Activity a, Video v, List<Video> queue, Runnable focus) {
        Cards.Item it = new Cards.Item();
        it.data = v;
        if (v.ep > 0) {
            it.title = "Серія " + v.ep + (v.epTitle.isEmpty() ? "" : " · " + v.epTitle);
            it.sub = v.series();
        } else {
            it.title = v.title;
            String f = v.shortFolder(), r = v.res();
            it.sub = f + (r.isEmpty() ? "" : (f.isEmpty() ? "" : " · ") + r);
        }
        boolean res = v.resumable(true);
        it.progress = res ? v.progress() : 0f;
        it.badge = res ? "ще " + Ui.dur(v.dur - v.pos) : Ui.dur(v.dur);
        it.done = v.done;
        it.image = v.thumb > 0 ? App.app.api.thumbUrl(v) : "";
        it.hue = v.hue();
        it.click = () -> play(a, queue, v, false);
        it.menu = () -> videoMenu(a, v, queue);
        it.focus = focus;
        return it;
    }

    static Cards.Item anime(Activity a, AnimeTitle t, Runnable focus) {
        Cards.Item it = new Cards.Item();
        it.data = t;
        it.poster = true;
        it.title = t.title;
        if (t.watched > 0 && t.watched < t.n) it.sub = "переглянуто " + t.watched + " з " + t.n;
        else it.sub = Ui.eps(t.n) + (t.ai > 0 ? " · субтитри ШІ" : "");
        it.badge = t.contEp > 0 && t.watched < t.n ? "серія " + t.contEp : "";
        it.progress = t.n > 0 && t.watched > 0 && t.watched < t.n ? (float) t.watched / t.n : 0f;
        it.done = t.n > 0 && t.watched >= t.n;
        it.image = t.cover;
        it.hue = Math.abs(t.sid.hashCode()) % 360;
        it.click = () -> openAnime(a, t.sid);
        it.menu = () -> {
            if (!t.contId.isEmpty()) {
                dialog(a).setTitle(t.title)
                        .setItems(new String[]{"Продовжити: серія " + t.contEp, "Відкрити тайтл"}, (d, w) -> {
                            if (w == 0) playAnimeCont(a, t);
                            else openAnime(a, t.sid);
                        }).show();
            } else {
                openAnime(a, t.sid);
            }
        };
        it.focus = focus;
        return it;
    }

    static void openAnime(Activity a, String sid) {
        a.startActivity(new Intent(a, AnimeActivity.class).putExtra("sid", sid));
    }

    /** Продовжити тайтл одразу з картки: дотягуємо серії, бо в списку їх немає. */
    static void playAnimeCont(Activity a, AnimeTitle t) {
        App.bg(a, () -> App.app.api.animeTitle(t.sid), full -> {
            App.app.remember(full.eps);
            Video v = App.app.video(full.contId.isEmpty() ? t.contId : full.contId);
            if (v != null) play(a, full.eps, v, false);
        }, e -> toast(a, "Не вдалося відкрити: " + e.getMessage()));
    }

    static void play(Activity a, List<Video> queue, Video v, boolean fromStart) {
        App.app.remember(queue);
        App.app.remember(java.util.Collections.singletonList(v));
        ArrayList<String> ids = new ArrayList<>();
        for (Video q : queue) ids.add(q.id);
        if (!ids.contains(v.id)) {
            ids.clear();
            ids.add(v.id);
        }
        Intent i = new Intent(a, PlayerActivity.class)
                .putStringArrayListExtra("ids", ids)
                .putExtra("id", v.id)
                .putExtra("fromStart", fromStart);
        a.startActivity(i);
    }

    static void videoMenu(Activity a, Video v, List<Video> queue) {
        List<String> opts = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (v.resumable(true)) {
            opts.add("▶  Продовжити з " + Ui.dur(v.pos));
            acts.add(() -> play(a, queue, v, false));
            opts.add("⟲  З початку");
            acts.add(() -> play(a, queue, v, true));
        } else {
            opts.add("▶  Дивитися");
            acts.add(() -> play(a, queue, v, false));
        }
        opts.add(v.vote == 1 ? "👍  Прибрати «подобається»" : "👍  Подобається");
        acts.add(() -> vote(a, v, v.vote == 1 ? 0 : 1));
        opts.add(v.vote == -1 ? "👎  Прибрати «не подобається»" : "👎  Не подобається");
        acts.add(() -> vote(a, v, v.vote == -1 ? 0 : -1));
        opts.add("ⓘ  Про файл");
        acts.add(() -> info(a, v));
        dialog(a).setTitle(v.ep > 0 ? v.series() + " · серія " + v.ep : v.title)
                .setItems(opts.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    private static void vote(Activity a, Video v, int vote) {
        App.bg(a, () -> {
            App.app.api.vote(v.id, vote);
            return true;
        }, ok -> {
            v.vote = vote;
            toast(a, vote == 1 ? "Позначено: подобається" : vote == -1 ? "Позначено: не подобається" : "Оцінку прибрано");
        }, e -> toast(a, "Не вдалося: " + e.getMessage()));
    }

    private static void info(Activity a, Video v) {
        StringBuilder s = new StringBuilder();
        s.append("Файл: ").append(v.file.isEmpty() ? v.title : v.file).append('\n');
        if (!v.folder.isEmpty()) s.append("Папка: ").append(v.folder).append('\n');
        if (v.w > 0) s.append("Кадр: ").append(v.w).append('×').append(v.h).append(" (").append(v.res()).append(")\n");
        if (!v.vc.isEmpty()) s.append("Кодеки: ").append(v.vc).append(v.ac.isEmpty() ? "" : " / " + v.ac).append('\n');
        if (v.dur > 0) s.append("Тривалість: ").append(Ui.dur(v.dur)).append('\n');
        if (v.size > 0) s.append("Розмір: ").append(Ui.size(v.size)).append('\n');
        s.append("Рейтинг: ").append(Math.round(v.score)).append(" · переглядів: ").append(v.views);
        dialog(a).setTitle(v.title).setMessage(s.toString()).setPositiveButton("Добре", null).show();
    }

    static void toast(Activity a, String s) {
        Toast.makeText(a, s, Toast.LENGTH_LONG).show();
    }
}
