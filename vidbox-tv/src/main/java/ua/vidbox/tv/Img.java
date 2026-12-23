package ua.vidbox.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Постери й кадри з кінотеатру. Телевізор слабкий (≈800 МБ), тому картинки зменшуються
 * до розміру картки ще під час декодування, а кеш у пам'яті обмежено.
 */
final class Img {
    private final Api api;
    private final LruCache<String, Bitmap> cache;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Map<ImageView, String> want = new HashMap<>();

    Img(Api api) {
        this.api = api;
        int max = (int) Math.min(Runtime.getRuntime().maxMemory() / 6, 48L * 1024 * 1024);
        cache = new LruCache<String, Bitmap>(max) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return b.getByteCount();
            }
        };
    }

    void clear() {
        cache.evictAll();
    }

    /** Показати картинку з адреси (повної або шляху на кінотеатрі) у view, розміром приблизно w×h. */
    void load(ImageView view, String url, int w, int h) {
        if (url == null || url.isEmpty()) {
            synchronized (want) {
                want.remove(view);
            }
            view.setImageDrawable(null);
            return;
        }
        final String full = url.startsWith("http") ? url : api.url(url);
        final String key = full + "@" + w;
        Bitmap b = cache.get(key);
        synchronized (want) {
            want.put(view, key);
        }
        if (b != null) {
            view.setImageBitmap(b);
            return;
        }
        view.setImageDrawable(null);
        pool.execute(() -> {
            synchronized (want) {
                if (!key.equals(want.get(view))) return;     // картку вже переписали під інше відео
            }
            Bitmap got = fetch(full, w, h);
            if (got == null) return;
            cache.put(key, got);
            App.main.post(() -> {
                synchronized (want) {
                    if (!key.equals(want.get(view))) return;
                }
                view.setImageBitmap(got);
                view.setAlpha(0f);
                view.animate().alpha(1f).setDuration(160).start();
            });
        });
    }

    private static Bitmap fetch(String url, int w, int h) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) return null;
            byte[] data;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                data = out.toByteArray();
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int s = 1;
            while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            // велике тло з 16-бітним кольором іде смугами, а карткам він заощаджує пам'ять
            d.inPreferredConfig = w > Ui.u(400) ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, d);
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
