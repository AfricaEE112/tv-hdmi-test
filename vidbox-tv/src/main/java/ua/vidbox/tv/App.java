package ua.vidbox.tv;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Спільне на всю апку: налаштування, зв'язок з VidBox, картинки, кеш відомих відео. */
public class App extends Application {

    static App app;

    Prefs prefs;
    Api api;
    Img img;

    /** Усі відомі відео за id: з бібліотеки й зі сторінок аніме (плеєр бере їх звідси). */
    final Map<String, Video> videos = new HashMap<>();
    /** Остання завантажена бібліотека (null — ще не було). */
    Library lib;

    static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService io = Executors.newFixedThreadPool(3);

    @Override
    public void onCreate() {
        super.onCreate();
        app = this;
        prefs = new Prefs(this);
        api = new Api(prefs);
        img = new Img(this, api);
        registerActivityLifecycleCallbacks(new Lock());
    }

    /** Апку закрито або згорнуто (Додому, вимкнення ТВ) — наступного разу знову пароль. */
    boolean locked;

    private final class Lock implements ActivityLifecycleCallbacks {
        private int started;

        @Override
        public void onActivityStarted(Activity a) {
            started++;
            if (locked && !(a instanceof MainActivity) && !(a instanceof ConnectActivity)) {
                // повернулись просто в плеєр чи тайтл — спершу пароль
                a.startActivity(new android.content.Intent(a, MainActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP));
                a.finish();
            }
        }

        @Override
        public void onActivityStopped(Activity a) {
            started = Math.max(0, started - 1);
            if (started == 0 && !a.isChangingConfigurations()) {
                prefs.token("");
                locked = prefs.auth();
            }
        }

        @Override
        public void onActivityCreated(Activity a, android.os.Bundle b) {
        }

        @Override
        public void onActivityResumed(Activity a) {
        }

        @Override
        public void onActivityPaused(Activity a) {
        }

        @Override
        public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) {
        }

        @Override
        public void onActivityDestroyed(Activity a) {
        }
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
                if (owner != null && (owner.isFinishing() || owner.isDestroyed())) {
                    return;
                }
                if (e == null) {
                    if (ok != null) ok.done(res);
                } else if (fail != null) {
                    fail.done(e);
                }
            });
        });
    }

    /** Фонова робота без відповіді (пінги перегляду, голоси). */
    static void fire(Runnable r) {
        io.execute(() -> {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        });
    }

    void remember(Iterable<Video> list) {
        synchronized (videos) {
            for (Video v : list) {
                videos.put(v.id, v);
            }
        }
    }

    Video video(String id) {
        synchronized (videos) {
            return videos.get(id);
        }
    }

    /** Після перегляду: локально оновити позицію, щоб «Продовжити» одразу було правильним. */
    void localPos(String id, double pos) {
        synchronized (videos) {
            Video v = videos.get(id);
            if (v != null) {
                v.pos = pos;
                v.posAt = System.currentTimeMillis() / 1000.0;
                v.last = v.posAt;
            }
        }
    }
}
