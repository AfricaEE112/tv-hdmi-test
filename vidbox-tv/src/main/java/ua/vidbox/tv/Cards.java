package ua.vidbox.tv;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Картки фільмів і серій, рядки й сітки, якими зручно ходити пультом. */
final class Cards {
    private Cards() {
    }

    /** Що показує картка: постер (poster) або широкий кадр. id — щоб повернути фокус після оновлення. */
    static final class Item {
        String id = "", title = "", sub = "", image = "", badge = "";
        float progress;
        boolean poster, done;
        int hue = 200;
        Runnable click, menu, focus;
    }

    // ── список, з якого фокус не «вистрибує» вбік на чужий рядок ──
    static class TvRecycler extends RecyclerView {
        TvRecycler(Context c) {
            super(c);
            setFocusable(false);
            setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
            setItemAnimator(null);
            Ui.noClip(this);
        }

        private boolean inside(View v) {
            if (v == null) return false;
            ViewParent p = v.getParent();
            while (p != null) {
                if (p == this) return true;
                p = p.getParent();
            }
            return false;
        }

        @Override
        public View focusSearch(View focused, int direction) {
            View r = super.focusSearch(focused, direction);
            if (inside(r)) return r;
            LayoutManager lm = getLayoutManager();
            boolean horizontal = lm instanceof LinearLayoutManager && !(lm instanceof GridLayoutManager)
                    && ((LinearLayoutManager) lm).getOrientation() == HORIZONTAL;
            if (horizontal) {
                if (direction == View.FOCUS_RIGHT) return focused;
                if (direction == View.FOCUS_LEFT && canScrollHorizontally(-1)) return focused;
            } else {
                if (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) return focused;
                if (direction == View.FOCUS_DOWN) return canScrollVertically(1) ? focused : (r == null ? focused : r);
                if (direction == View.FOCUS_UP && canScrollVertically(-1)) return focused;
            }
            return r;
        }
    }

    /** Поставити фокус на картку з цим id (прокрутити, якщо вона за краєм). false — такої немає. */
    static boolean focus(TvRecycler rv, String id) {
        int at = ((Adapter) rv.getAdapter()).indexOf(id);
        if (at < 0) return false;
        rv.scrollToPosition(at);
        focusAt(rv, at, 10);
        return true;
    }

    /** Картка з'являється лише після розкладки, тож пробуємо кілька разів. */
    private static void focusAt(TvRecycler rv, int at, int tries) {
        rv.postDelayed(() -> {
            View v = rv.getLayoutManager().findViewByPosition(at);
            if (v != null) v.requestFocus();
            else if (tries > 0) focusAt(rv, at, tries - 1);
        }, 30);
    }

    static TvRecycler row(Context c, List<Item> items, float width) {
        TvRecycler rv = new TvRecycler(c);
        rv.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        rv.setAdapter(new Adapter(items, width));
        rv.setPadding(Ui.u(44), Ui.u(10), Ui.u(44), Ui.u(14));
        rv.setHasFixedSize(true);
        return rv;
    }

    static TvRecycler grid(Context c, List<Item> items, float width, int columns) {
        TvRecycler rv = new TvRecycler(c);
        rv.setLayoutManager(new GridLayoutManager(c, columns));
        rv.setAdapter(new Adapter(items, width));
        rv.setPadding(Ui.u(44), Ui.u(10), Ui.u(44), Ui.u(40));
        return rv;
    }

    static final class Adapter extends RecyclerView.Adapter<Holder> {
        final List<Item> items;
        final float width;

        Adapter(List<Item> items, float width) {
            this.items = new ArrayList<>(items);
            this.width = width;
        }

        int indexOf(String id) {
            for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(id)) return i;
            return -1;
        }

        void set(List<Item> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).poster ? 1 : 0;
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int type) {
            return new Holder(parent.getContext(), width, type == 1);
        }

        @Override
        public void onBindViewHolder(Holder h, int position) {
            h.bind(items.get(position));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final LinearLayout box;
        final FrameLayout frame;
        final ImageView img;
        final TextView title, sub, badge, initial, done;
        final View bar, barBg;
        final int w, h;
        Item item;

        Holder(Context c, float width, boolean poster) {
            super(new LinearLayout(c));
            box = (LinearLayout) itemView;
            box.setOrientation(LinearLayout.VERTICAL);
            box.setFocusable(true);
            box.setClickable(true);
            Ui.noClip(box);
            w = Ui.u(width);
            h = poster ? Math.round(w * 1.5f) : Math.round(w * 9f / 16f);
            int gap = Ui.u(8);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(w + gap * 2, -2);
            box.setLayoutParams(lp);
            box.setPadding(gap, gap, gap, gap);

            frame = new FrameLayout(c);
            GradientDrawable bg = Ui.round(Ui.pal.bg3, 10);
            frame.setBackground(bg);
            frame.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Ui.u(10));
                }
            });
            frame.setClipToOutline(true);

            initial = Ui.title(c, "", poster ? 42 : 34);
            initial.setTextColor(Ui.alpha(Ui.pal.fg, 0.55f));
            initial.setGravity(Gravity.CENTER);
            frame.addView(initial, Ui.frame(-1, -1, Gravity.CENTER));

            img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(img, Ui.frame(-1, -1, Gravity.CENTER));

            badge = Ui.text(c, "", 11, 0xFFFFFFFF);
            badge.setBackground(Ui.round(0xB0000000, 5));
            badge.setPadding(Ui.u(6), Ui.u(3), Ui.u(6), Ui.u(3));
            FrameLayout.LayoutParams bp = Ui.frame(-2, -2, Gravity.END | Gravity.BOTTOM);
            bp.setMargins(0, 0, Ui.u(7), Ui.u(9));
            frame.addView(badge, bp);

            done = Ui.text(c, "✓", 14, Ui.pal.on);
            done.setTypeface(Typeface.DEFAULT_BOLD);
            done.setGravity(Gravity.CENTER);
            done.setBackground(Ui.round(Ui.pal.acc, 12));
            FrameLayout.LayoutParams dp = Ui.frame(Ui.u(24), Ui.u(24), Gravity.END | Gravity.TOP);
            dp.setMargins(0, Ui.u(7), Ui.u(7), 0);
            frame.addView(done, dp);

            barBg = new View(c);
            barBg.setBackgroundColor(0x66000000);
            frame.addView(barBg, Ui.frame(-1, Ui.u(4), Gravity.BOTTOM));
            bar = new View(c);
            bar.setBackgroundColor(Ui.pal.acc);
            frame.addView(bar, Ui.frame(0, Ui.u(4), Gravity.BOTTOM | Gravity.START));

            // рамка фокусу поверх картинки
            frame.setForeground(Ui.states(Ui.outline(0, Ui.pal.acc, 3, 10), Ui.outline(0, 0x00000000, 1, 10)));
            box.addView(frame, new LinearLayout.LayoutParams(w, h));

            title = Ui.text(c, "", 14, Ui.pal.fg);
            Ui.oneLine(title);
            box.addView(title, Ui.lin(w, -2, 0, Ui.u(8), 0, 0));
            sub = Ui.text(c, "", 12, Ui.pal.mute);
            Ui.oneLine(sub);
            box.addView(sub, Ui.lin(w, -2, 0, Ui.u(4), 0, 0));

            box.setOnFocusChangeListener((v, has) -> {
                frame.setSelected(has);
                float s = has ? 1.07f : 1f;
                frame.animate().scaleX(s).scaleY(s).translationZ(has ? Ui.u(10) : 0).setDuration(150).start();
                title.setTextColor(has ? Ui.pal.acc2 : Ui.pal.fg);
                if (has && item != null && item.focus != null) item.focus.run();
            });
            box.setOnClickListener(v -> {
                if (item != null && item.click != null) item.click.run();
            });
            box.setOnLongClickListener(v -> {
                if (item != null && item.menu != null) {
                    item.menu.run();
                    return true;
                }
                return false;
            });
            box.setOnKeyListener((v, code, e) -> {
                if (e.getAction() == KeyEvent.ACTION_UP && code == KeyEvent.KEYCODE_MENU && item != null && item.menu != null) {
                    item.menu.run();
                    return true;
                }
                return false;
            });
        }

        void bind(Item it) {
            item = it;
            title.setText(it.title);
            sub.setText(it.sub);
            sub.setVisibility(it.sub.isEmpty() ? View.GONE : View.VISIBLE);
            badge.setText(it.badge);
            badge.setVisibility(it.badge.isEmpty() ? View.GONE : View.VISIBLE);
            done.setVisibility(it.done ? View.VISIBLE : View.GONE);
            String t = it.title.trim();
            initial.setText(t.isEmpty() ? "?" : t.substring(0, 1).toUpperCase());
            frame.setBackground(Ui.round(Ui.placeholder(it.hue), 10));
            boolean p = it.progress > 0.01f;
            bar.setVisibility(p ? View.VISIBLE : View.GONE);
            barBg.setVisibility(p ? View.VISIBLE : View.GONE);
            if (p) {
                ViewGroup.LayoutParams lp = bar.getLayoutParams();
                lp.width = Math.max(Ui.u(4), Math.round(w * Math.min(1f, it.progress)));
                bar.setLayoutParams(lp);
            }
            App.app.img.load(img, it.image, w, h);
        }
    }

    /** Заголовок над рядком карток. */
    static View header(Context c, String title, String sub) {
        LinearLayout l = Ui.hbox(c);
        l.setGravity(Gravity.BOTTOM);
        l.setPadding(Ui.u(52), Ui.u(14), Ui.u(52), 0);
        TextView t = Ui.title(c, title, 19);
        l.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(c, "  ·  " + sub, 13, Ui.pal.mute);
            Ui.oneLine(s);
            l.addView(s);
        }
        return l;
    }
}
