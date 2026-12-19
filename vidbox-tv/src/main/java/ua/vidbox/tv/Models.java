package ua.vidbox.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Дані з VidBox (ті самі поля, що бачить сайт і апка для телефона). */
final class Models {
    private Models() {
    }

    static double d(JSONObject o, String k) {
        if (o == null || o.isNull(k)) return 0;
        double v = o.optDouble(k, 0);
        return Double.isNaN(v) ? 0 : v;
    }

    static String s(JSONObject o, String k) {
        return o == null || o.isNull(k) ? "" : o.optString(k, "");
    }

    static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        if (a != null) {
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        }
        return out;
    }

    static Library library(JSONObject o) {
        Library l = new Library();
        JSONArray a = o.optJSONArray("videos");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) l.videos.add(Video.parse(a.optJSONObject(i)));
        }
        l.folders = strings(o.optJSONArray("folders"));
        l.ffmpeg = o.optBoolean("ffmpeg");
        l.spriteN = Math.max(2, o.optInt("spriteN", 20));
        JSONObject c = o.optJSONObject("cfg");
        if (c != null) {
            l.autoplayNext = c.optBoolean("autoplay_next", true);
            l.nextDelay = c.optInt("next_delay", 8);
            l.resume = c.optBoolean("resume", true);
            l.theme = c.optString("theme", "arch");
            if (!c.isNull("hataTheme")) l.hataTheme = c.optString("hataTheme", "");
        }
        return l;
    }

    static Week week(JSONObject o) {
        Week w = new Week();
        w.hero = s(o, "hero");
        JSONArray a = o.optJSONArray("sections");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                Week.Section s = new Week.Section();
                s.key = s(x, "key");
                s.title = s(x, "title");
                s.sub = s(x, "sub");
                s.ids = strings(x.optJSONArray("ids"));
                w.sections.add(s);
            }
        }
        return w;
    }

    static List<AnimeTitle> animeList(JSONObject o) {
        List<AnimeTitle> out = new ArrayList<>();
        JSONArray a = o.optJSONArray("titles");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) out.add(AnimeTitle.parse(a.optJSONObject(i)));
        }
        return out;
    }

    /** Порівняння назв «як людина»: Серія 2 < Серія 10, без різниці великих літер. */
    static final Comparator<String> NATURAL = new Comparator<String>() {
        private final Collator col;

        {
            col = Collator.getInstance(new Locale("uk"));
            col.setStrength(Collator.SECONDARY);
        }

        @Override
        public int compare(String a, String b) {
            int i = 0, j = 0;
            while (i < a.length() && j < b.length()) {
                boolean da = Character.isDigit(a.charAt(i)), db = Character.isDigit(b.charAt(j));
                int ei = i, ej = j;
                while (ei < a.length() && Character.isDigit(a.charAt(ei)) == da) ei++;
                while (ej < b.length() && Character.isDigit(b.charAt(ej)) == db) ej++;
                int c;
                if (da && db) {
                    String na = strip0(a.substring(i, ei)), nb = strip0(b.substring(j, ej));
                    c = na.length() != nb.length() ? na.length() - nb.length() : na.compareTo(nb);
                } else {
                    synchronized (col) {
                        c = col.compare(a.substring(i, ei), b.substring(j, ej));
                    }
                }
                if (c != 0) return c;
                i = ei;
                j = ej;
            }
            return (a.length() - i) - (b.length() - j);
        }

        private String strip0(String x) {
            int k = 0;
            while (k < x.length() - 1 && x.charAt(k) == '0') k++;
            return x.substring(k);
        }
    };

    static final Comparator<Video> BY_NAME = (a, b) -> NATURAL.compare(a.title, b.title);
}

final class Video {
    String id = "", title = "", folder = "", ext = "", file = "", vc = "", ac = "";
    long size, thumb, sprite;
    double added, dur, pos, posAt, score, last;
    int w, h, vote, views;
    boolean prep, ready;
    /** Для серій аніме: номер і назва серії, чи переглянута. */
    int ep;
    String epTitle = "";
    boolean done;

    static Video parse(JSONObject o) {
        Video v = new Video();
        v.id = Models.s(o, "id");
        v.title = Models.s(o, "title");
        v.folder = Models.s(o, "folder");
        v.ext = Models.s(o, "ext");
        v.file = Models.s(o, "file");
        v.vc = Models.s(o, "vc");
        v.ac = Models.s(o, "ac");
        v.size = o.optLong("size");
        v.thumb = o.optLong("thumb");
        v.sprite = o.optLong("sprite");
        v.added = Models.d(o, "added");
        v.dur = Models.d(o, "dur");
        v.pos = Models.d(o, "pos");
        v.posAt = Models.d(o, "posAt");
        v.score = Models.d(o, "score");
        v.last = Models.d(o, "last");
        v.w = o.optInt("w");
        v.h = o.optInt("h");
        v.vote = o.optInt("vote");
        v.views = o.optInt("views");
        v.prep = o.optBoolean("prep");
        v.ready = o.optBoolean("ready");
        v.ep = o.optInt("ep");
        v.epTitle = Models.s(o, "etitle");
        v.done = o.optBoolean("done");
        return v;
    }

    /** Для серії аніме — назва тайтлу (сервер шле «Тайтл · Серія 3 — назва»). */
    String series() {
        if (ep <= 0) return title;
        int i = title.indexOf(" · Серія ");
        return i > 0 ? title.substring(0, i) : title;
    }

    boolean resumable(boolean resume) {
        return resume && pos > 15 && dur > 0 && pos < dur * 0.95;
    }

    /** Менша сторона кадру — «висота» для 1080p/720p. */
    int resKey() {
        int m = Math.min(w, h);
        return m > 0 ? m : h;
    }

    String res() {
        int x = resKey();
        if (x <= 0) return "";
        if (x >= 2000) return "4K";
        if (x >= 1400) return "1440p";
        if (x >= 1000) return "1080p";
        if (x >= 700) return "720p";
        if (x >= 460) return "480p";
        return x + "p";
    }

    float progress() {
        return dur > 0 && pos > 0 ? (float) Math.min(1, pos / dur) : 0f;
    }

    /** Колір заглушки, поки немає обкладинки (стабільний для кожного відео). */
    int hue() {
        try {
            return Integer.parseInt(id.substring(0, Math.min(4, id.length())), 16) % 360;
        } catch (Exception e) {
            return 200;
        }
    }

    String shortFolder() {
        String f = folder.replace('\\', '/');
        while (f.endsWith("/")) f = f.substring(0, f.length() - 1);
        int i = f.lastIndexOf('/');
        return i >= 0 ? f.substring(i + 1) : f;
    }
}

final class Library {
    final List<Video> videos = new ArrayList<>();
    List<String> folders = new ArrayList<>();
    boolean ffmpeg;
    int spriteN = 20;
    boolean autoplayNext = true;
    int nextDelay = 8;
    boolean resume = true;
    String theme = "arch";
    String hataTheme = "";
}

final class Week {
    String hero = "";
    final List<Section> sections = new ArrayList<>();

    static final class Section {
        String key = "", title = "", sub = "";
        List<String> ids = new ArrayList<>();
    }
}

final class AnimeTitle {
    String sid = "", title = "", cover = "";
    int n, watched, ai;
    double lastAt;
    /** Що дивитись далі: id серії, номер, позиція. */
    String contId = "";
    int contEp;
    double contPos, contDur;
    final List<Video> eps = new ArrayList<>();
    // з AniList
    List<String> alt = new ArrayList<>();
    int year, episodes, score;
    String format = "", desc = "";
    List<String> genres = new ArrayList<>();

    static AnimeTitle parse(JSONObject o) {
        AnimeTitle a = new AnimeTitle();
        a.sid = Models.s(o, "sid");
        a.title = Models.s(o, "title");
        a.cover = Models.s(o, "cover");
        a.n = o.optInt("n");
        a.watched = o.optInt("watched");
        a.ai = o.optInt("ai");
        a.lastAt = Models.d(o, "lastAt");
        JSONObject c = o.optJSONObject("cont");
        if (c != null) {
            a.contId = Models.s(c, "id");
            a.contEp = c.optInt("ep");
            a.contPos = Models.d(c, "pos");
            a.contDur = Models.d(c, "dur");
        }
        JSONArray eps = o.optJSONArray("eps");
        if (eps != null) {
            for (int i = 0; i < eps.length(); i++) a.eps.add(Video.parse(eps.optJSONObject(i)));
        }
        JSONObject m = o.optJSONObject("meta");
        if (m != null && m.optInt("id") != 0) {
            for (String k : new String[]{"english", "romaji", "native"}) {
                String t = Models.s(m, k);
                if (!t.isEmpty() && !t.equals(a.title) && !a.alt.contains(t) && a.alt.size() < 2) a.alt.add(t);
            }
            a.year = m.optInt("year");
            a.episodes = m.optInt("episodes");
            a.score = m.optInt("score");
            a.format = Models.s(m, "format");
            a.desc = Models.s(m, "desc");
            a.genres = Models.strings(m.optJSONArray("genres"));
        }
        return a;
    }

    static String formatName(String f) {
        switch (f) {
            case "TV": return "серіал";
            case "TV_SHORT": return "короткий серіал";
            case "MOVIE": return "фільм";
            case "SPECIAL": return "спешл";
            case "MUSIC": return "кліп";
            default: return f;
        }
    }
}

/** Субтитри окремим файлом (поруч із відео або зроблені ШІ) — для ExoPlayer як WebVTT. */
final class ExtSub {
    int n;
    String lang = "", label = "";
    boolean ai;
}

final class Hello {
    String app = "", version = "", host = "";
    int port = 8800;
    boolean auth;

    static Hello parse(JSONObject o) {
        Hello h = new Hello();
        h.app = Models.s(o, "app");
        h.version = Models.s(o, "version");
        h.host = Models.s(o, "host");
        h.port = o.optInt("port", 8800);
        h.auth = o.optBoolean("auth");
        return h;
    }
}
