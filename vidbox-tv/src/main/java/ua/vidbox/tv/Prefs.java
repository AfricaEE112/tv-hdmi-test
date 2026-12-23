package ua.vidbox.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

/** Налаштування самого телевізора. Спільне з сайтом (автоперехід, «продовжувати») живе на Хаті. */
final class Prefs {
    static final String FILE = "kino";
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        migrate(c.getSharedPreferences("vidbox", Context.MODE_PRIVATE));
    }

    /**
     * Версії 1.x тримали налаштування в іншому файлі й ходили на інший порт. Беремо звідти адресу Хати
     * й звички перегляду, решту стираємо.
     */
    private void migrate(SharedPreferences old) {
        if (old.getAll().isEmpty()) return;
        if (!p.contains("server")) {
            SharedPreferences.Editor e = p.edit()
                    .putString("quality", old.getString("quality", "auto"))
                    .putBoolean("subs_off", old.getBoolean("subs_off", false))
                    .putInt("subs_size", old.getInt("subs_size", 1))
                    .putInt("seek_step", old.getInt("seek_step", 10));
            String host = Uri.parse(old.getString("server", "")).getHost();
            if (host != null && !host.isEmpty()) e.putString("server", "http://" + host + ":" + Api.PORT);
            e.apply();
        }
        old.edit().clear().apply();
    }

    /** Адреса кінотеатру, напр. http://192.168.3.200:8810 (порожньо — ще не підключались). */
    String server() {
        return p.getString("server", "");
    }

    void server(String v) {
        p.edit().putString("server", v).apply();
    }

    /** Якість: auto, orig, 1080, 720, 480. */
    String quality() {
        return p.getString("quality", "auto");
    }

    void quality(String v) {
        p.edit().putString("quality", v).apply();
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
        return Math.max(0, Math.min(2, p.getInt("subs_size", 1)));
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

    /** Порядок у списках: new, name, year, rate. */
    String sort() {
        return p.getString("sort", "new");
    }

    void sort(String v) {
        p.edit().putString("sort", v).apply();
    }
}
