package ua.vidbox.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;

/** Картки з даних кінотеатру і що робити, коли їх натиснули. */
final class Nav {
    private Nav() {
    }

    static AlertDialog.Builder dialog(Activity a) {
        return new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    /** Постер: відкриває сторінку фільму чи серіалу. */
    static Cards.Item poster(Activity a, Title t, Runnable focus) {
        Cards.Item it = new Cards.Item();
        it.id = t.id;
        it.poster = true;
        it.title = t.title;
        it.sub = t.brief();
        it.image = t.poster > 0 ? t.posterUrl() : t.thumbUrl();
        it.done = t.done;
        if (t.film()) it.progress = t.started() && t.dur > 0 ? (float) (t.pos / t.dur) : 0;
        else it.progress = !t.done && t.n > 0 ? (float) t.seen / t.n : 0;
        it.hue = t.hue();
        it.click = () -> open(a, t.id);
        it.menu = () -> menu(a, t);
        it.focus = focus;
        return it;
    }

    /** «Продовжити перегляд»: широкий кадр, OK одразу вмикає відео. */
    static Cards.Item resume(Activity a, Title t, Runnable focus) {
        Cards.Item it = poster(a, t, focus);
        double pos = t.film() ? t.pos : t.cont.pos, dur = t.film() ? t.dur : t.cont.dur;
        boolean mid = pos > 5 && dur > pos;
        String left = mid ? "ще " + Ui.len(dur - pos) : "наступна серія";
        it.poster = false;
        it.sub = t.film() ? left : t.cont.label() + ", " + left;
        it.image = t.back > 0 || t.film() ? t.wideUrl() : Ep.thumbUrl(t.cont.id, t.cont.thumb);
        it.progress = mid ? (float) (pos / dur) : 0;
        it.click = () -> play(a, t.playId(), false);
        return it;
    }

    private static void menu(Activity a, Title t) {
        String play = !t.started() ? "Дивитися" : t.film() ? "Продовжити з " + Ui.dur(t.pos) : "Продовжити: " + t.cont.label();
        dialog(a).setTitle(t.title).setItems(new String[]{play, "Докладніше"}, (d, w) -> {
            if (w == 0) play(a, t.playId(), false);
            else open(a, t.id);
        }).show();
    }

    static void open(Activity a, String titleId) {
        a.startActivity(new Intent(a, TitleActivity.class).putExtra("id", titleId));
    }

    static void play(Activity a, String videoId, boolean fromStart) {
        a.startActivity(new Intent(a, PlayerActivity.class).putExtra("id", videoId).putExtra("fromStart", fromStart));
    }

    static void seen(Activity a, List<String> ids, boolean val, Runnable then) {
        App.bg(a, () -> {
            App.app.api.seen(ids, val);
            return true;
        }, ok -> then.run(), e -> toast(a, "Не вдалося: " + e.getMessage()));
    }

    static void seen(Activity a, String id, boolean val, Runnable then) {
        seen(a, Collections.singletonList(id), val, then);
    }

    static void toast(Activity a, String s) {
        Toast.makeText(a, s, Toast.LENGTH_LONG).show();
    }
}
