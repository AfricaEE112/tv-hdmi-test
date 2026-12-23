package ua.vidbox.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Дані з кінотеатру (ті самі поля, що бачить його сайт). */
final class Models {
    private Models() {
    }

    interface Parse<T> {
        T from(JSONObject o);
    }

    static double d(JSONObject o, String k) {
        double v = o.isNull(k) ? 0 : o.optDouble(k, 0);
        return Double.isNaN(v) ? 0 : v;
    }

    static String s(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    static <T> List<T> list(JSONObject o, String k, Parse<T> p) {
        List<T> out = new ArrayList<>();
        JSONArray a = o.optJSONArray(k);
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x != null) out.add(p.from(x));
        }
        return out;
    }

    private static final Collator UK = Collator.getInstance(new Locale("uk"));
    static final Comparator<Title> BY_NAME = (a, b) -> UK.compare(a.title, b.title);
}

/** Усе, що є в кінотеатрі: /api/all. */
final class Library {
    List<Title> films, shows, anime;
    final List<Title> all = new ArrayList<>();
    Cfg cfg;
    /** Відповідь сервера як є: щоб не перемальовувати екран, коли нічого не змінилось. */
    String raw = "";

    static Library parse(JSONObject o) {
        Library l = new Library();
        l.raw = o.toString();
        l.films = Models.list(o, "films", Title::parse);
        l.shows = Models.list(o, "shows", Title::parse);
        l.anime = Models.list(o, "anime", Title::parse);
        l.all.addAll(l.films);
        l.all.addAll(l.shows);
        l.all.addAll(l.anime);
        l.cfg = Cfg.parse(o);
        return l;
    }
}

final class Cfg {
    boolean ffmpeg = true, autoplayNext = true, resume = true;
    int nextDelay = 8;

    static Cfg parse(JSONObject o) {
        Cfg c = new Cfg();
        c.ffmpeg = o.optBoolean("ffmpeg");
        JSONObject x = o.optJSONObject("cfg");
        if (x != null) {
            c.autoplayNext = x.optBoolean("autoplay_next", true);
            c.resume = x.optBoolean("resume", true);
            c.nextDelay = x.optInt("next_delay", 8);
        }
        return c;
    }
}

/** Фільм, серіал або аніме. Поля після «сторінка» є лише у відповіді /api/title. */
final class Title {
    String id, kind, title, orig, res, find;
    int year;
    double rating, at, added;
    long poster, back;
    List<String> genres;
    boolean done;
    /** Кадр із відео, якщо постера немає. */
    String thumbId = "";
    long thumb;
    // фільм
    String vid;
    double pos, dur;
    // серіал чи аніме: що дивитись далі (null — ще не починали) і перша серія
    int n, seen, seasons;
    Ep cont;
    String start;
    // сторінка
    String desc;
    int runtime;
    List<String> by, cast;
    List<FileInfo> files;
    List<Season> list;

    static Title parse(JSONObject o) {
        Title t = new Title();
        t.id = Models.s(o, "id");
        t.kind = Models.s(o, "kind");
        t.title = Models.s(o, "title");
        t.orig = Models.s(o, "orig");
        t.res = Models.s(o, "res");
        t.find = Models.s(o, "find");
        t.year = o.optInt("year");
        t.rating = Models.d(o, "rating");
        t.at = Models.d(o, "at");
        t.added = Models.d(o, "added");
        t.poster = o.optLong("poster");
        t.back = o.optLong("back");
        t.genres = Models.strings(o.optJSONArray("genres"));
        t.done = o.optBoolean("done");
        JSONArray th = o.optJSONArray("thumb");
        if (th != null) {
            t.thumbId = th.optString(0);
            t.thumb = th.optLong(1);
        }
        t.vid = Models.s(o, "vid");
        t.pos = Models.d(o, "pos");
        t.dur = Models.d(o, "dur");
        t.n = o.optInt("n");
        t.seen = o.optInt("seen");
        t.seasons = o.optInt("seasons");
        JSONObject c = o.optJSONObject("cont");
        if (c != null) {
            t.cont = Ep.parse(c);
            t.cont.n = c.optInt("ep", -1);
            t.cont.season = c.optInt("season");
        }
        t.start = Models.s(o, "start");
        t.desc = Models.s(o, "desc");
        t.runtime = o.optInt("runtime");
        t.by = Models.strings(o.optJSONArray("by"));
        t.cast = Models.list(o, "cast", x -> Models.s(x, "name"));
        t.files = Models.list(o, "files", FileInfo::parse);
        t.list = Models.list(o, "list", Season::parse);
        return t;
    }

    boolean film() {
        return "film".equals(kind);
    }

    /** Почали, але не додивились. */
    boolean started() {
        return film() ? pos > 60 && !done : cont != null;
    }

    /** Відео, з якого почне «Дивитися» або «Продовжити». */
    String playId() {
        return film() ? vid : cont != null ? cont.id : start;
    }

    String posterUrl() {
        return poster == 0 ? "" : ("anime".equals(kind) ? "/anime/cover/" + id.substring(1) : "/poster/" + id) + "?v=" + poster;
    }

    String thumbUrl() {
        return Ep.thumbUrl(thumbId, thumb);
    }

    /** Широка картинка: тло з опису або кадр із відео. */
    String wideUrl() {
        return back > 0 ? "/back/" + id + "?v=" + back : thumbUrl();
    }

    int hue() {
        return Math.abs(id.hashCode() % 360);
    }

    /** «2024  ·  2 год 46 хв  ·  ★ 8,2  ·  фантастика» */
    String facts() {
        List<String> f = new ArrayList<>();
        if (year > 0) f.add(String.valueOf(year));
        if (film()) {
            String len = Ui.len(runtime > 0 ? runtime * 60 : dur);
            if (!len.isEmpty()) f.add(len);
            if (!res.isEmpty()) f.add(res);
        } else {
            f.add((seasons > 1 ? Ui.seasons(seasons) + ", " : "") + Ui.eps(n));
        }
        if (rating > 0) f.add("★ " + String.format(Locale.US, "%.1f", rating).replace('.', ','));
        if (!genres.isEmpty()) f.add(android.text.TextUtils.join(", ", genres.subList(0, Math.min(3, genres.size()))));
        return android.text.TextUtils.join("  ·  ", f);
    }

    /** Коротко під карткою. */
    String brief() {
        String b = film() ? res : seasons > 1 ? Ui.seasons(seasons) : Ui.eps(n);
        return year > 0 ? year + (b.isEmpty() ? "" : ", " + b) : b;
    }

    List<String> videoIds() {
        List<String> out = new ArrayList<>();
        for (FileInfo f : files) out.add(f.id);
        for (Season s : list) for (Ep e : s.eps) out.add(e.id);
        return out;
    }
}

final class FileInfo {
    String id, file, res;
    long size;

    static FileInfo parse(JSONObject o) {
        FileInfo f = new FileInfo();
        f.id = Models.s(o, "id");
        f.file = Models.s(o, "file");
        f.res = Models.s(o, "res");
        f.size = o.optLong("size");
        return f;
    }
}

final class Season {
    int n;
    String name;
    List<Ep> eps;

    static Season parse(JSONObject o) {
        Season s = new Season();
        s.n = o.optInt("n");
        s.name = Models.s(o, "name");
        s.eps = Models.list(o, "eps", Ep::parse);
        return s;
    }
}

final class Ep {
    String id, title, desc, still;
    /** Номер серії; -1 — без номера. */
    int n, season;
    long thumb;
    double pos, dur;
    boolean done;

    static Ep parse(JSONObject o) {
        Ep e = new Ep();
        e.id = Models.s(o, "id");
        e.n = o.optInt("n", -1);
        e.title = Models.s(o, "title");
        e.desc = Models.s(o, "desc");
        e.still = Models.s(o, "still");
        e.thumb = o.optLong("thumb");
        e.pos = Models.d(o, "pos");
        e.dur = Models.d(o, "dur");
        e.done = o.optBoolean("done");
        return e;
    }

    static String thumbUrl(String id, long v) {
        return v > 0 ? "/thumb/" + id + "?v=" + v : "";
    }

    /** «С2, серія 5» */
    String label() {
        return (season > 0 ? "С" + season + ", " : "") + (n >= 0 ? "серія " + n : "серія");
    }
}

/** Усе для плеєра: саме відео й наступна серія. */
final class Play {
    Video v, next;

    static Play parse(JSONObject o) {
        Play p = new Play();
        p.v = Video.parse(o.optJSONObject("v"));
        JSONObject n = o.optJSONObject("next");
        if (n != null) p.next = Video.parse(n);
        return p;
    }
}

final class Video {
    String id, title, sub, vc, ac;
    double dur, pos;
    int w, h;
    boolean prep, ready;

    static Video parse(JSONObject o) {
        Video v = new Video();
        v.id = Models.s(o, "id");
        v.title = Models.s(o, "title");
        // «Кінотеатр/Сезон 1, серія 2 — Назва»: перше слово сайту, решта — підпис
        String f = Models.s(o, "folder");
        int cut = f.indexOf('/');
        v.sub = cut < 0 ? "" : f.substring(cut + 1);
        v.vc = Models.s(o, "vc");
        v.ac = Models.s(o, "ac");
        v.dur = Models.d(o, "dur");
        v.pos = Models.d(o, "pos");
        v.w = o.optInt("w");
        v.h = o.optInt("h");
        v.prep = o.optBoolean("prep");
        v.ready = o.optBoolean("ready");
        return v;
    }

    /** Менша сторона кадру — «висота» для 1080p/720p. */
    int resKey() {
        int m = Math.min(w, h);
        return m > 0 ? m : h;
    }

    String res() {
        int x = Math.max(w, h);
        return x <= 0 ? "" : x >= 3000 ? "4K" : x >= 1800 ? "1080p" : x >= 1200 ? "720p" : "SD";
    }
}

/** Субтитри окремим файлом (поруч із відео або зроблені ШІ) — для ExoPlayer як WebVTT. */
final class ExtSub {
    int n;
    String lang, label;
    boolean ai;
}

/** Візитка кінотеатру: /api/hello. */
final class Hello {
    String host;
}
