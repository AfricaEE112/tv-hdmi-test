package ua.vidbox.tv;

import android.content.Context;
import android.content.SharedPreferences;

/** Налаштування самої ТВ-апки. Спільне з сайтом (тема, автоперехід, рейтинг) живе на ПК. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("vidbox", Context.MODE_PRIVATE);
        if (p.contains("token")) p.edit().remove("token").apply();    // старий збережений вхід (версія 1.0)
    }

    private String s(String k, String d) {
        return p.getString(k, d);
    }

    private void put(String k, String v) {
        p.edit().putString(k, v).apply();
    }

    /** Адреса VidBox, напр. http://192.168.3.200:8800 (порожньо — ще не підключались). */
    String server() {
        return s("server", "");
    }

    void server(String v) {
        put("server", v);
    }

    /**
     * Вхід живе лише в пам'яті, поки апка відкрита: на диск не пишеться, тож після кожного
     * запуску (і повернення до апки) VidBox знову просить пароль.
     */
    private static String sessionToken = "";

    String token() {
        return sessionToken;
    }

    void token(String v) {
        sessionToken = v == null ? "" : v;
    }

    /** На цьому VidBox увімкнено пароль (тоді апка щоразу просить його). */
    boolean auth() {
        return p.getBoolean("auth", false);
    }

    void auth(boolean v) {
        p.edit().putBoolean("auth", v).apply();
    }

    /** Якість: auto, orig, 1080, 720, 480. */
    String quality() {
        return s("quality", "auto");
    }

    void quality(String v) {
        put("quality", v);
    }

    /** Субтитри вимкнені (для всіх відео). */
    boolean subsOff() {
        return p.getBoolean("subs_off", false);
    }

    void subsOff(boolean v) {
        p.edit().putBoolean("subs_off", v).apply();
    }

    /** Розмір субтитрів: 0 — звичайні, 1 — великі, 2 — дуже великі. */
    int subsSize() {
        return p.getInt("subs_size", 1);
    }

    void subsSize(int v) {
        p.edit().putInt("subs_size", v).apply();
    }

    /** Крок перемотки кнопками ◀ ▶, секунди. */
    int seekStep() {
        return p.getInt("seek_step", 10);
    }

    void seekStep(int v) {
        p.edit().putInt("seek_step", v).apply();
    }

    String libSort() {
        return s("lib_sort", "added");
    }

    void libSort(String v) {
        put("lib_sort", v);
    }

    String libFolder() {
        return s("lib_folder", "");
    }

    void libFolder(String v) {
        put("lib_folder", v);
    }

    /** Тема з VidBox на ПК (останнє відоме значення, щоб екран не блимав при запуску). */
    String theme() {
        return s("theme", "arch");
    }

    void theme(String v) {
        put("theme", v);
    }

    SharedPreferences raw() {
        return p;
    }
}
