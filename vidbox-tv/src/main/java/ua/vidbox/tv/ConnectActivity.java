package ua.vidbox.tv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Перший запуск: знайти VidBox у мережі (або ввести адресу) і, якщо треба, увійти з паролем. */
public class ConnectActivity extends Activity {

    private Discovery discovery;
    private LinearLayout found;
    private TextView status;
    private EditText manual;
    private boolean busy, autoTried;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        FrameLayout root = new FrameLayout(this);
        LinearLayout col = Ui.vbox(this);
        col.setPadding(Ui.u(90), Ui.u(56), Ui.u(90), Ui.u(30));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        TextView logo = Ui.title(this, "▶_ VidBox", 40);
        logo.setTextColor(Ui.pal.acc);
        col.addView(logo);
        TextView hint = Ui.text(this, "Домашня відеотека на телевізорі. Шукаю VidBox у мережі…", 17, Ui.pal.mute);
        col.addView(hint, Ui.lin(-1, -2, 0, Ui.u(10), 0, Ui.u(24)));

        status = Ui.monoText(this, "", 13, Ui.pal.mute);
        col.addView(status, Ui.lin(-1, -2, 0, 0, 0, Ui.u(10)));

        found = Ui.vbox(this);
        col.addView(found, Ui.lin(-1, -2));

        TextView or = Ui.text(this, "Або введіть адресу з вікна VidBox (напр. 192.168.3.200:8800):", 15, Ui.pal.mute);
        col.addView(or, Ui.lin(-1, -2, 0, Ui.u(26), 0, Ui.u(10)));
        LinearLayout line = Ui.hbox(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        manual = new EditText(this);
        manual.setSingleLine(true);
        manual.setHint("192.168.3.200:8800");
        manual.setTextColor(Ui.pal.fg);
        manual.setHintTextColor(Ui.alpha(Ui.pal.mute, 0.7f));
        manual.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.u(17));
        manual.setTypeface(Ui.mono);
        manual.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        manual.setImeOptions(EditorInfo.IME_ACTION_GO);
        manual.setPadding(Ui.u(16), Ui.u(10), Ui.u(16), Ui.u(10));
        manual.setBackground(Ui.states(Ui.outline(Ui.pal.bg3, Ui.pal.acc, 2, 10), Ui.outline(Ui.pal.bg2, Ui.pal.line, 1, 10)));
        manual.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_GO || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                connect(Api.normalize(manual.getText().toString()), null);
                return true;
            }
            return false;
        });
        line.addView(manual, Ui.lin(Ui.u(360), -2));
        TextView go = Ui.button(this, "Підключитися", v -> connect(Api.normalize(manual.getText().toString()), null));
        line.addView(go, Ui.lin(-2, -2, Ui.u(16), 0, 0, 0));
        TextView again = Ui.button(this, "Шукати ще раз", v -> search());
        line.addView(again, Ui.lin(-2, -2, Ui.u(12), 0, 0, 0));
        col.addView(line);

        TextView my = Ui.monoText(this, "", 12, Ui.alpha(Ui.pal.mute, 0.8f));
        String ip = Discovery.myIp();
        my.setText(ip.isEmpty() ? "Телевізор не в мережі: перевірте Wi-Fi або кабель" : "Адреса телевізора: " + ip);
        col.addView(my, Ui.lin(-1, -2, 0, Ui.u(26), 0, 0));

        setContentView(root);

        String forced = getIntent().getStringExtra("server");     // для перевірки на емуляторі
        if (forced != null && !forced.isEmpty()) {
            manual.setText(forced);
            connect(Api.normalize(forced), null);
        } else {
            search();
        }
    }

    private void search() {
        if (discovery != null) discovery.stop();
        found.removeAllViews();
        status.setText("Шукаю…");
        autoTried = false;
        List<String> known = new ArrayList<>();
        known.add(App.app.prefs.server());
        known.add(Discovery.HATA);
        discovery = new Discovery(this);
        discovery.start(known, new Discovery.Listener() {
            @Override
            public void found(String base, Hello h) {
                addFound(base, h);
            }

            @Override
            public void finished() {
                status.setText(found.getChildCount() == 0
                        ? "Не знайшов VidBox. Перевірте, що Хата (або ПК) увімкнена і телевізор у тій самій мережі."
                        : "Пошук завершено");
            }
        });
    }

    private void addFound(String base, Hello h) {
        TextView row = Ui.text(this, "", 17, Ui.pal.fg);
        row.setText((h.host.isEmpty() ? "VidBox" : h.host) + "   " + base.replace("http://", "")
                + (h.version.isEmpty() ? "" : "   v" + h.version) + (h.auth ? "   🔒" : ""));
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(Ui.u(18), Ui.u(14), Ui.u(18), Ui.u(14));
        row.setBackground(Ui.states(Ui.outline(Ui.alpha(Ui.pal.acc, 0.2f), Ui.pal.acc, 2, 12), Ui.round(Ui.alpha(Ui.pal.fg, 0.05f), 12)));
        row.setOnClickListener(v -> connect(base, h));
        found.addView(row, Ui.lin(-1, -2, 0, 0, 0, Ui.u(8)));
        if (found.getChildCount() == 1) row.requestFocus();
        status.setText("Знайдено: " + found.getChildCount());
        // перший знайдений VidBox — підключаємось самі (у домі він зазвичай один)
        if (!autoTried) {
            autoTried = true;
            connect(base, h);
        }
    }

    private void connect(String base, Hello known) {
        if (base.isEmpty() || busy) return;
        busy = true;
        status.setText("Підключаюсь до " + base + "…");
        App.bg(this, () -> {
            Hello h = known != null ? known : Api.hello(base, 4000);
            if (h == null) throw new Exception("За адресою " + base + " VidBox не відповідає");
            return h;
        }, h -> {
            busy = false;
            if (h.auth) askPassword(base, h);
            else done(base, "");
        }, e -> {
            busy = false;
            status.setText(e.getMessage());
        });
    }

    private void askPassword(String base, Hello h) {
        String saved = base.equals(App.app.prefs.server()) ? App.app.prefs.token() : "";
        if (!saved.isEmpty()) {
            // збережений вхід ще дійсний?
            App.bg(this, () -> {
                App.app.prefs.server(base);
                App.app.api.get("/api/status");
                return true;
            }, ok -> done(base, saved), e -> showPasswordDialog(base, h));
            return;
        }
        showPasswordDialog(base, h);
    }

    private void showPasswordDialog(String base, Hello h) {
        EditText pw = new EditText(this);
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setSingleLine(true);
        pw.setHint("Пароль VidBox");
        Nav.dialog(this).setTitle("Пароль для " + (h.host.isEmpty() ? base : h.host))
                .setMessage("На VidBox увімкнено пароль. Введіть його один раз — телевізор запам'ятає вхід.")
                .setView(pw)
                .setPositiveButton("Увійти", (d, w) -> {
                    String p = pw.getText().toString();
                    status.setText("Входжу…");
                    App.bg(this, () -> Api.login(base, p), tok -> done(base, tok), e -> {
                        status.setText(e.getMessage());
                        showPasswordDialog(base, h);
                    });
                })
                .setNegativeButton("Скасувати", null)
                .show();
    }

    private void done(String base, String token) {
        if (discovery != null) discovery.stop();
        boolean changed = !base.equals(App.app.prefs.server());
        App.app.prefs.server(base);
        App.app.prefs.token(token);
        if (changed) {
            App.app.lib = null;
            App.app.img.clear();
        }
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @Override
    protected void onDestroy() {
        if (discovery != null) discovery.stop();
        super.onDestroy();
    }
}
