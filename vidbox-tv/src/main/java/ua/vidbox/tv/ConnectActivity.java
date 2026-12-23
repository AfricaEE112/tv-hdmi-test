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

/** Перший запуск: знайти кінотеатр у мережі або ввести його адресу. */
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

        TextView logo = Ui.title(this, "Кіно", 40);
        logo.setTextColor(Ui.pal.acc);
        col.addView(logo);
        TextView hint = Ui.text(this, "Фільми, серіали й аніме з Хати. Шукаю кінотеатр у мережі…", 17, Ui.pal.mute);
        col.addView(hint, Ui.lin(-1, -2, 0, Ui.u(10), 0, Ui.u(24)));

        status = Ui.text(this, "", 13, Ui.pal.mute);
        col.addView(status, Ui.lin(-1, -2, 0, 0, 0, Ui.u(10)));

        found = Ui.vbox(this);
        col.addView(found, Ui.lin(-1, -2));

        TextView or = Ui.text(this, "Або введіть адресу Хати (напр. 192.168.3.200):", 15, Ui.pal.mute);
        col.addView(or, Ui.lin(-1, -2, 0, Ui.u(26), 0, Ui.u(10)));
        LinearLayout line = Ui.hbox(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        manual = new EditText(this);
        manual.setSingleLine(true);
        manual.setHint("192.168.3.200");
        manual.setTextColor(Ui.pal.fg);
        manual.setHintTextColor(Ui.alpha(Ui.pal.mute, 0.7f));
        manual.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.u(17));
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

        TextView my = Ui.text(this, "", 12, Ui.alpha(Ui.pal.mute, 0.8f));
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
        discovery = new Discovery();
        discovery.start(known, new Discovery.Listener() {
            @Override
            public void found(String base, Hello h) {
                addFound(base, h);
            }

            @Override
            public void finished() {
                status.setText(found.getChildCount() == 0
                        ? "Кінотеатру не знайшов. Перевірте, що Хата ввімкнена, телевізор у тій самій мережі, а кінотеатр увімкнено в панелі Хати, розділ «Кіно»."
                        : "Пошук завершено");
            }
        });
    }

    private void addFound(String base, Hello h) {
        TextView row = Ui.text(this, "", 17, Ui.pal.fg);
        row.setText((h.host.isEmpty() ? "Кінотеатр" : h.host) + "   " + base.replace("http://", ""));
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(Ui.u(18), Ui.u(14), Ui.u(18), Ui.u(14));
        row.setBackground(Ui.states(Ui.outline(Ui.alpha(Ui.pal.acc, 0.2f), Ui.pal.acc, 2, 12), Ui.round(Ui.alpha(Ui.pal.fg, 0.05f), 12)));
        row.setOnClickListener(v -> connect(base, h));
        found.addView(row, Ui.lin(-1, -2, 0, 0, 0, Ui.u(8)));
        if (found.getChildCount() == 1) row.requestFocus();
        status.setText("Знайдено: " + found.getChildCount());
        // перший знайдений кінотеатр — підключаємось самі (у домі він зазвичай один)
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
            if (h == null) throw new Exception("За адресою " + base + " кінотеатр не відповідає");
            return h;
        }, h -> {
            busy = false;
            done(base);
        }, e -> {
            busy = false;
            status.setText(e.getMessage());
        });
    }

    private void done(String base) {
        if (discovery != null) discovery.stop();
        App.app.prefs.server(base);
        App.app.img.clear();
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @Override
    protected void onDestroy() {
        if (discovery != null) discovery.stop();
        super.onDestroy();
    }
}
