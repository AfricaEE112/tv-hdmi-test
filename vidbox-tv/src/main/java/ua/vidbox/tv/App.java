package ua.vidbox.tv;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Спільне на весь застосунок: налаштування, зв'язок з кінотеатром, картинки. */
public class App extends Application {

    static App app;

    Prefs prefs;
    Api api;
    Img img;
    /** Налаштування перегляду з кінотеатру (оновлюються разом зі списком). */
    Cfg cfg = new Cfg();

    static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService io = Executors.newFixedThreadPool(3);
    private static final ExecutorService pings = Executors.newSingleThreadExecutor();

    @Override
    public void onCreate() {
        super.onCreate();
        app = this;
        prefs = new Prefs(this);
        api = new Api(prefs);
        img = new Img(api);
    }

    interface Job<T> {
        T run() throws Exception;
    }

    interface Done<T> {
        void done(T t);
    }

    /** Робота у фоні; результат або помилка — у головному потоці, якщо екран ще живий. */
    static <T> void bg(Activity owner, Job<T> job, Done<T> ok, Done<Exception> fail) {
        io.execute(() -> {
            T r = null;
            Exception err = null;
            try {
                r = job.run();
            } catch (Exception e) {
                err = e;
            }
            final T res = r;
            final Exception e = err;
            main.post(() -> {
                if (owner.isFinishing() || owner.isDestroyed()) return;
                if (e == null) ok.done(res);
                else fail.done(e);
            });
        });
    }

    /** Повідомити кінотеатру, де зупинились. По одному й по порядку. */
    static void ping(JSONObject o) {
        pings.execute(() -> {
            try {
                app.api.ping(o);
            } catch (Exception ignored) {
            }
        });
    }

    /** Дочекатись останньої позиції з плеєра, інакше «Продовжити» прийде старим. Лише з фонового потоку. */
    static void awaitPings() {
        try {
            pings.submit(() -> {
            }).get(4, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }
}
