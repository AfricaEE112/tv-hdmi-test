package ua.vidbox.tv;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Цеглинки інтерфейсу. Усе міряється в «одиницях» екрана шириною 960: так вигляд однаковий
 * на будь-якому телевізорі, хоч він каже, що він 720p, хоч 1080p, хоч 1366×768.
 */
final class Ui {
    private Ui() {
    }

    static float unit = 1f;
    static Typeface display = Typeface.DEFAULT_BOLD, mono = Typeface.MONOSPACE, monoBold = Typeface.MONOSPACE;
    static Pal pal = Pal.byId("arch", "");
    private static boolean fontsLoaded;

    static void init(Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int w = Math.max(dm.widthPixels, dm.heightPixels);
        unit = w / 960f;
        if (!fontsLoaded) {
            fontsLoaded = true;
            try {
                display = Typeface.createFromAsset(a.getAssets(), "inter_display_extrabold.otf");
                mono = Typeface.createFromAsset(a.getAssets(), "dejavu_mono.ttf");
                monoBold = Typeface.createFromAsset(a.getAssets(), "dejavu_mono_bold.ttf");
            } catch (Throwable ignored) {
            }
        }
        pal = Pal.byId(App.app.prefs.theme(), App.app.prefs.raw().getString("hata_theme", ""));
    }

    static int u(float x) {
        return Math.round(x * unit);
    }

    // ── палітра: ті самі теми, що на сайті VidBox ──
    static final class Pal {
        final String id;
        final int bg, bg2, bg3, line, fg, mute, acc, acc2, on;

        Pal(String id, int bg, int bg2, int bg3, int line, int fg, int mute, int acc, int acc2, int on) {
            this.id = id;
            this.bg = 0xFF000000 | bg;
            this.bg2 = 0xFF000000 | bg2;
            this.bg3 = 0xFF000000 | bg3;
            this.line = 0xFF000000 | line;
            this.fg = 0xFF000000 | fg;
            this.mute = 0xFF000000 | mute;
            this.acc = 0xFF000000 | acc;
            this.acc2 = 0xFF000000 | acc2;
            this.on = 0xFF000000 | on;
        }

        static final Pal[] ALL = {
                new Pal("arch", 0x0c0f14, 0x141922, 0x1c2330, 0x2a3344, 0xe1e6ef, 0x8590a3, 0x1793d1, 0x56c5f2, 0x031018),
                new Pal("tokyo", 0x16161e, 0x1a1b26, 0x24283b, 0x2f3549, 0xc0caf5, 0x7a83a8, 0x7aa2f7, 0xbb9af7, 0x11131c),
                new Pal("catppuccin", 0x11111b, 0x1e1e2e, 0x313244, 0x45475a, 0xcdd6f4, 0x9399b2, 0xcba6f7, 0x89b4fa, 0x1e1e2e),
                new Pal("dracula", 0x1e1f29, 0x282a36, 0x343746, 0x44475a, 0xf8f8f2, 0x9ea4c8, 0xbd93f9, 0xff79c6, 0x21222c),
                new Pal("gruvbox", 0x1d2021, 0x282828, 0x3c3836, 0x504945, 0xebdbb2, 0xa89984, 0xfe8019, 0xb8bb26, 0x1d2021),
                new Pal("cinema", 0x070b14, 0x0e1524, 0x18223a, 0x24324f, 0xe8eef8, 0x8b9ab5, 0x2ea8ff, 0x8a6bff, 0x03111f),
                new Pal("nord", 0x21262f, 0x2b313c, 0x363e4c, 0x454e60, 0xeceff4, 0x9aa5b9, 0x88c0d0, 0xb48ead, 0x1b222c),
                new Pal("sweet", 0x100e1a, 0x1a1729, 0x272239, 0x3a3354, 0xf5f1ff, 0xa69fc6, 0xff4fd8, 0x38d9f5, 0x24061f),
                new Pal("exodia", 0x09060f, 0x130e1e, 0x1e162f, 0x30254a, 0xefe9ff, 0xa395c8, 0xb56bff, 0x46f59a, 0x14061f),
                new Pal("projector", 0x0f1420, 0x161d2b, 0x1f2839, 0x2c3649, 0xede6d8, 0x8f99aa, 0xf2b544, 0xff7a59, 0x1c1508),
                new Pal("chai", 0x161511, 0x1d1b16, 0x28251e, 0x4d473d, 0xece4d2, 0xa39a86, 0x7cc6b1, 0xe3c16f, 0x14130f),
                new Pal("nich", 0x181825, 0x1e1e2e, 0x313244, 0x45475a, 0xcdd6f4, 0xa6adc8, 0x89b4fa, 0xcba6f7, 0x11111b),
                new Pal("lain", 0x16181e, 0x1c1e25, 0x272a33, 0x4a5062, 0xdfe3ee, 0x9aa1b4, 0xb4c3f0, 0xe8a0b4, 0x161820),
                new Pal("yahoda", 0x220c1b, 0x2a1022, 0x3a1630, 0x6b2f5a, 0xf6dcec, 0xc99bb8, 0xf4a6d7, 0xc9a4f5, 0x2a1022),
                new Pal("nothing", 0x000000, 0x0a0a0a, 0x161616, 0x3a3a3a, 0xf2f2f2, 0xa3a3a3, 0xf2f2f2, 0xe8352f, 0x000000),
        };

        /** «hata» — як схема в панелі Хати; світлий «Папір» на телевізорі замінюємо на «Чай». */
        static Pal byId(String id, String hata) {
            String real = "hata".equals(id) ? (hata == null || hata.isEmpty() ? "chai" : hata) : id;
            if ("papir".equals(real)) real = "chai";
            for (Pal p : ALL) if (p.id.equals(real)) return p;
            return ALL[0];
        }
    }

    static int alpha(int color, float a) {
        return (Math.round(a * 255) << 24) | (color & 0xFFFFFF);
    }

    // ── текст ──
    static TextView text(Context c, CharSequence s, float size, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size));
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView title(Context c, CharSequence s, float size) {
        TextView t = text(c, s, size, pal.fg);
        t.setTypeface(display);
        t.setLetterSpacing(-0.01f);
        return t;
    }

    static TextView monoText(Context c, CharSequence s, float size, int color) {
        TextView t = text(c, s, size, color);
        t.setTypeface(mono);
        return t;
    }

    static void oneLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(u(radius));
        return g;
    }

    static GradientDrawable outline(int fill, int stroke, float width, float radius) {
        GradientDrawable g = round(fill, radius);
        g.setStroke(Math.max(1, u(width)), stroke);
        return g;
    }

    static Drawable states(Drawable focused, Drawable normal) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_selected}, focused);
        s.addState(new int[]{}, normal);
        return s;
    }

    /** Кнопка-«пігулка»: у фокусі заливається кольором теми. */
    static TextView button(Context c, CharSequence label, View.OnClickListener click) {
        TextView b = text(c, label, 15, pal.fg);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(u(18), u(9), u(18), u(9));
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(states(round(pal.acc, 20), round(alpha(pal.fg, 0.08f), 20)));
        b.setOnFocusChangeListener((v, has) -> {
            ((TextView) v).setTextColor(has ? pal.on : pal.fg);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
        b.setOnClickListener(click);
        return b;
    }

    /** Рядок налаштувань: ліворуч назва, праворуч значення. */
    static LinearLayout settingRow(Context c, String name, TextView value, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(u(20), u(13), u(20), u(13));
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackground(states(outline(alpha(pal.acc, 0.18f), pal.acc, 2, 12), round(alpha(pal.fg, 0.04f), 12)));
        TextView n = text(c, name, 16, pal.fg);
        r.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        value.setTextColor(pal.mute);
        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(15));
        r.addView(value, new LinearLayout.LayoutParams(-2, -2));
        r.setOnClickListener(click);
        return r;
    }

    static void lift(View v, float scale) {
        v.setOnFocusChangeListener((x, has) -> {
            float s = has ? scale : 1f;
            x.animate().scaleX(s).scaleY(s).translationZ(has ? u(12) : 0).setDuration(150).start();
        });
    }

    static FrameLayout.LayoutParams frame(int w, int h, int gravity) {
        return new FrameLayout.LayoutParams(w, h, gravity);
    }

    static LinearLayout.LayoutParams lin(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lin(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    static void noClip(ViewGroup g) {
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }

    static ColorDrawable solid(int c) {
        return new ColorDrawable(c);
    }

    /** Заглушка для картки без картинки: колір із відтінком від id відео. */
    static int placeholder(int hue) {
        return Color.HSVToColor(new float[]{hue, 0.45f, 0.32f});
    }

    // ── формати ──
    static String dur(double sec) {
        if (sec <= 0 || Double.isNaN(sec)) return "";
        long s = Math.round(sec);
        long h = s / 3600, m = s % 3600 / 60, ss = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, ss) : String.format(Locale.US, "%d:%02d", m, ss);
    }

    /** «1 відео», «3 відео» — тут незмінне; для серій — відмінювання. */
    static String eps(int n) {
        int a = n % 100, b = n % 10;
        String w = a >= 11 && a <= 14 ? "серій" : b == 1 ? "серія" : b >= 2 && b <= 4 ? "серії" : "серій";
        return n + " " + w;
    }

    static String size(long bytes) {
        if (bytes <= 0) return "";
        double g = bytes / 1073741824.0;
        if (g >= 1) return String.format(Locale.US, "%.1f ГБ", g);
        return String.format(Locale.US, "%.0f МБ", bytes / 1048576.0);
    }
}
