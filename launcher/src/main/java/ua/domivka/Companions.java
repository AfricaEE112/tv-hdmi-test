package ua.domivka;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/**
 * Застосунки-супутники з того самого релізу «latest», що й Домівка (зараз — «Кіно»).
 * Якщо такого застосунку на телевізорі ще немає, Домівка сама пропонує його встановити —
 * без флешки: завантажує APK і відкриває системний встановлювач. Оновлює він себе вже сам.
 */
final class Companions {

    static final class Companion {
        final String pkg, name, json, apk, pitch;

        Companion(String pkg, String name, String json, String apk, String pitch) {
            this.pkg = pkg;
            this.name = name;
            this.json = json;
            this.apk = apk;
            this.pitch = pitch;
        }
    }

    // пакет і назви файлів — від першої версії, інакше встановлений застосунок не оновиться
    static final Companion[] ALL = {
            new Companion("ua.vidbox.tv", "Кіно", "vidbox-tv.json", "vidbox-tv.apk",
                    "Домашній кінотеатр Хати на телевізорі: фільми, серіали й аніме, "
                            + "«продовжити перегляд», українські субтитри, керування пультом."),
    };

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Set<String> promptedThisSession = new HashSet<>();
    private static boolean busy;

    private Companions() {
    }

    static boolean isApkName(String name) {
        for (Companion c : ALL) if (c.apk.equals(name)) return true;
        return false;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    /** Версія встановленого застосунку або -1, якщо його немає. */
    static int installedCode(Context c, String pkg) {
        try {
            return c.getPackageManager().getPackageInfo(pkg, 0).versionCode;
        } catch (Throwable t) {
            return -1;
        }
    }

    static int availableCode(Context c, Companion x) {
        return prefs(c).getInt("comp_" + x.pkg + "_code", 0);
    }

    static String availableName(Context c, Companion x) {
        return prefs(c).getString("comp_" + x.pkg + "_name", "");
    }

    /** Рядок для меню Домівки: «Встановити Кіно» / «Оновити Кіно до версії 2.0» або null. */
    static String menuLabel(Context c, Companion x) {
        int have = installedCode(c, x.pkg), avail = availableCode(c, x);
        if (have < 0) return "Встановити " + x.name + (avail > 0 ? " (" + availableName(c, x) + ")" : "");
        if (avail > have) return "Оновити " + x.name + " до версії " + availableName(c, x);
        return null;
    }

    /**
     * Перевірити реліз і, якщо застосунку немає, запропонувати встановити. Тихо: раз на 6 год,
     * не частіше одного разу за сеанс, і не тоді, коли користувач сказав «не пропонувати».
     * manual — з меню: завжди перевіряє і показує результат.
     */
    static void checkAndPrompt(Activity a, boolean manual) {
        if (!manual && Updater.availableName(a) != null) return;   // спершу хай оновиться сама Домівка
        long last = prefs(a).getLong("comp_last_check", 0);
        boolean due = System.currentTimeMillis() - last > Updater.CHECK_EVERY_MS;
        if (!manual && !due) {
            for (Companion x : ALL) maybePrompt(a, x, false);
            return;
        }
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            boolean ok = false;
            for (Companion x : ALL) {
                try {
                    JSONObject j = new JSONObject(Updater.get(Updater.BASE + x.json));
                    prefs(app).edit()
                            .putInt("comp_" + x.pkg + "_code", j.getInt("versionCode"))
                            .putString("comp_" + x.pkg + "_name", j.getString("versionName"))
                            .apply();
                    ok = true;
                } catch (Throwable ignored) {
                }
            }
            if (ok) prefs(app).edit().putLong("comp_last_check", System.currentTimeMillis()).apply();
            final boolean fine = ok;
            main.post(() -> {
                if (a.isFinishing()) return;
                if (!fine) {
                    if (manual) toast(app, "Не вдалося перевірити: перевірте інтернет");
                    return;
                }
                for (Companion x : ALL) maybePrompt(a, x, manual);
            });
        }, "companions-check").start();
    }

    private static void maybePrompt(Activity a, Companion x, boolean manual) {
        int avail = availableCode(a, x);
        if (avail <= 0) return;
        int have = installedCode(a, x.pkg);
        if (have >= 0) {
            // уже стоїть — оновлення пропонує він сам; з меню — можна оновити й звідси
            if (manual && avail > have) install(a, x);
            else if (manual) toast(a, x.name + " уже встановлено, версія найновіша");
            return;
        }
        if (!manual && (prefs(a).getBoolean("comp_" + x.pkg + "_never", false) || promptedThisSession.contains(x.pkg))) return;
        promptedThisSession.add(x.pkg);
        AlertDialog d0 = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Встановити " + x.name + "?")
                .setMessage(x.pitch + "\n\nЗавантажу і відкрию встановлення — займе хвилину. "
                        + "Потім " + x.name + " з'явиться серед застосунків.")
                .setPositiveButton("Встановити", (d, w) -> install(a, x))
                .setNegativeButton("Пізніше", null)
                .setNeutralButton("Не пропонувати", (d, w) -> {
                    prefs(a).edit().putBoolean("comp_" + x.pkg + "_never", true).apply();
                    toast(a, x.name + " можна встановити пізніше: Menu → «Встановити " + x.name + "»");
                })
                .show();
        // на пульті OK має означати «Встановити», а не крайню ліву «Не пропонувати»
        android.widget.Button yes = d0.getButton(AlertDialog.BUTTON_POSITIVE);
        if (yes != null) yes.post(yes::requestFocus);
    }

    static void install(Activity activity, Companion x) {
        if (busy) return;
        busy = true;
        final AlertDialog progress = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(x.name)
                .setMessage("Завантажую...")
                .setCancelable(false)
                .show();
        final Context app = activity.getApplicationContext();
        new Thread(() -> {
            File out = new File(app.getCacheDir(), x.apk);
            boolean ok = Updater.download(Updater.BASE + x.apk, out, percent ->
                    main.post(() -> progress.setMessage("Завантажую... " + percent + "%")));
            main.post(() -> {
                busy = false;
                try {
                    progress.dismiss();
                } catch (Throwable ignored) {
                }
                if (!ok) {
                    toast(app, "Не вдалося завантажити " + x.name);
                    return;
                }
                Intent install = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(Uri.parse("content://" + UpdateProvider.AUTHORITY + "/" + x.apk),
                                "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    activity.startActivity(install);
                } catch (Throwable t) {
                    toast(app, "Не вдалося відкрити встановлювач: " + t.getClass().getSimpleName());
                }
            });
        }, "companion-download").start();
    }

    private static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }
}
