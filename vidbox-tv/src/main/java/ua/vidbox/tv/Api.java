package ua.vidbox.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Зв'язок з VidBox. Токен входу йде в кукі «vb», як і на сайті. */
final class Api {

    static final class AuthException extends IOException {
        AuthException() {
            super("auth");
        }
    }

    private final Prefs prefs;

    Api(Prefs prefs) {
        this.prefs = prefs;
    }

    String base() {
        String b = prefs.server();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    String url(String path) {
        return base() + path;
    }

    /** Кукі для запитів до свого VidBox (і для плеєра, і для картинок). */
    String cookie() {
        String t = prefs.token();
        return t.isEmpty() ? null : "vb=" + t;
    }

    String thumbUrl(Video v) {
        return url("/thumb/" + v.id + "?v=" + v.thumb);
    }

    String frameUrl(Video v, int i) {
        return url("/frame/" + v.id + "/" + i + "?v=" + v.sprite);
    }

    String streamUrl(Video v, boolean raw) {
        return url("/stream/" + v.id + (raw ? "?raw=1" : ""));
    }

    String liveUrl(Video v, int h, double t) {
        return url("/live/" + v.id + "?h=" + h + "&t=" + String.format(Locale.US, "%.2f", t));
    }

    String subUrl(Video v, int n, double offset) {
        return url("/subs/" + v.id + "/" + n + ".vtt") + (offset > 0 ? "?offset=" + String.format(Locale.US, "%.3f", offset) : "");
    }

    // ── запити ──

    private static HttpURLConnection open(String url, String cookie, int connectMs, int readMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        c.setUseCaches(false);
        if (cookie != null) c.setRequestProperty("Cookie", cookie);
        return c;
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private static JSONObject result(HttpURLConnection c) throws IOException {
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String body = in == null ? "" : read(in);
        if (code == 401) {
            if (body.contains("auth")) throw new AuthException();
            throw new IOException(errorOf(body, "Неправильний пароль"));
        }
        if (code >= 400) throw new IOException(errorOf(body, "HTTP " + code));
        try {
            return new JSONObject(body.isEmpty() ? "{}" : body);
        } catch (Exception e) {
            throw new IOException("Відповідь не схожа на VidBox");
        }
    }

    private static String errorOf(String body, String dflt) {
        try {
            String e = new JSONObject(body).optString("error");
            return e.isEmpty() ? dflt : e;
        } catch (Exception x) {
            return dflt;
        }
    }

    JSONObject get(String path) throws IOException {
        HttpURLConnection c = open(url(path), cookie(), 6000, 30000);
        try {
            return result(c);
        } finally {
            c.disconnect();
        }
    }

    JSONObject post(String path, JSONObject body) throws IOException {
        return postTo(url(path), body, cookie(), 6000, 30000);
    }

    private static JSONObject postTo(String url, JSONObject body, String cookie, int connectMs, int readMs) throws IOException {
        HttpURLConnection c = open(url, cookie, connectMs, readMs);
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            byte[] data = body == null ? new byte[0] : body.toString().getBytes(StandardCharsets.UTF_8);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(data);
            }
            return result(c);
        } finally {
            c.disconnect();
        }
    }

    // ── VidBox ──

    Library library() throws IOException {
        return Models.library(get("/api/library"));
    }

    Week week() throws IOException {
        return Models.week(get("/api/week"));
    }

    List<AnimeTitle> anime() throws IOException {
        return Models.animeList(get("/api/anime"));
    }

    AnimeTitle animeTitle(String sid) throws IOException {
        return AnimeTitle.parse(get("/api/anime/" + sid));
    }

    /** Сторінка тайтлу за id будь-якої його серії (для «наступна серія» з плеєра). */
    AnimeTitle animeByEp(String videoId) throws IOException {
        return AnimeTitle.parse(get("/api/anime/ep/" + videoId));
    }

    List<ExtSub> extSubs(String id) throws IOException {
        List<ExtSub> out = new ArrayList<>();
        JSONArray a = get("/api/subs/" + id).optJSONArray("subs");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !o.optBoolean("ext")) continue;
            ExtSub s = new ExtSub();
            s.n = o.optInt("n");
            s.lang = Models.s(o, "lang");
            s.label = Models.s(o, "label");
            s.ai = o.optBoolean("ai");
            out.add(s);
        }
        return out;
    }

    void ping(JSONObject o) throws IOException {
        post("/api/ping", o);
    }

    void vote(String id, int vote) throws IOException {
        post("/api/vote", json("id", id, "vote", vote));
    }

    /** Стан MP4-копії: state = none | working | ready | error. */
    JSONObject prepare(String id, boolean force) throws IOException {
        return post("/api/prepare/" + id + (force ? "?mode=h264" : ""), null);
    }

    JSONObject prepareStatus(String id) throws IOException {
        return get("/api/prepare/" + id);
    }

    /** Візитка сервера (без пароля). null — там не VidBox або не відповідає. */
    static Hello hello(String base, int timeoutMs) {
        try {
            HttpURLConnection c = open(trim(base) + "/api/hello", null, timeoutMs, timeoutMs + 600);
            try {
                Hello h = Hello.parse(result(c));
                return "VidBox".equals(h.app) ? h : null;
            } finally {
                c.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Вхід з паролем. Повертає токен (порожній, якщо пароль на ПК вимкнено). */
    static String login(String base, String password) throws IOException {
        JSONObject o = postTo(trim(base) + "/api/login", json("password", password), "vb=", 6000, 15000);
        if (!o.optBoolean("ok")) throw new IOException(o.optString("error", "Неправильний пароль"));
        return o.optString("token");
    }

    /** JSON з пар «ключ, значення» без перевірених винятків. */
    static JSONObject json(Object... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        } catch (org.json.JSONException ignored) {
        }
        return o;
    }

    static String trim(String b) {
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    /** Що ввів користувач («192.168.3.200», «hata.local:8800») → http://адреса:порт. */
    static String normalize(String input) {
        String s = input.trim();
        if (s.isEmpty()) return s;
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
        s = trim(s);
        String hostPart = s.substring(s.indexOf("//") + 2);
        if (!hostPart.contains(":") && s.startsWith("http://")) s += ":8800";
        return s;
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
