package ua.vidbox.tv;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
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
    static Typeface display = Typeface.DEFAULT_BOLD;
    static final Pal pal = new Pal();
    private static boolean fontsLoaded;

    static void init(Activity a) {
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int w = Math.max(dm.widthPixels, dm.heightPixels);
        unit = w / 960f;
        // без непрозорого тла вікна старі кадри лишаються під новими
        a.getWindow().setBackgroundDrawable(new ColorDrawable(pal.bg));
        if (!fontsLoaded) {
            fontsLoaded = true;
            try {
                display = Typeface.createFromAsset(a.getAssets(), "inter_display_extrabold.otf");
            } catch (Throwable ignored) {
            }
        }
    }

    static int u(float x) {
        return Math.round(x * unit);
    }

    /** Кольори кінотеатру, ті самі, що на його сайті: оксамит темної зали. */
    static final class Pal {
        final int bg = 0xFF170A10, bg2 = 0xFF241119, bg3 = 0xFF351A24, line = 0xFF4A2632, fg = 0xFFFDF0E8, mute = 0xFFC3A3A4,
                acc = 0xFFF0525A, acc2 = 0xFFFFB48A, on = 0xFF2A0508;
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

    /** Перехід кольору тла з прозорістю від першого до останнього числа. */
    static GradientDrawable fade(GradientDrawable.Orientation o, float... alphas) {
        int[] c = new int[alphas.length];
        for (int i = 0; i < c.length; i++) c[i] = alpha(pal.bg, alphas[i]);
        return new GradientDrawable(o, c);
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

    /** Кнопка з кількох, одна з яких вибрана (вкладка, сезон). */
    static void chosen(TextView b, boolean on) {
        int normal = on ? pal.fg : pal.mute;
        b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{pal.on, normal}));
        b.setBackground(states(round(pal.acc, 20), round(on ? pal.bg3 : 0, 20)));
        b.setOnFocusChangeListener(null);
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

    /** Заглушка для картки без картинки: колір із відтінком від id. */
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

    /** «2 год 46 хв» */
    static String len(double sec) {
        long m = Math.round(sec / 60);
        if (sec <= 0) return "";
        if (m < 1) return "менше хвилини";
        return m < 60 ? m + " хв" : m / 60 + " год" + (m % 60 > 0 ? " " + m % 60 + " хв" : "");
    }

    private static String plural(int n, String one, String few, String many) {
        int a = n % 100, b = n % 10;
        return n + " " + (a >= 11 && a <= 14 ? many : b == 1 ? one : b >= 2 && b <= 4 ? few : many);
    }

    static String eps(int n) {
        return plural(n, "серія", "серії", "серій");
    }

    static String seasons(int n) {
        return plural(n, "сезон", "сезони", "сезонів");
    }

    static String size(long bytes) {
        if (bytes <= 0) return "";
        double g = bytes / 1073741824.0;
        if (g >= 1) return String.format(Locale.US, "%.1f ГБ", g);
        return String.format(Locale.US, "%.0f МБ", bytes / 1048576.0);
    }
}
