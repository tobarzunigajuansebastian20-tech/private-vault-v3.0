package com.privatevault.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import com.privatevault.app.core.Calculator;

public class CalculatorActivity extends PublicActivity {
    private final Calculator calc = new Calculator();
    private TextView display, preview;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = ui.column();
        page.addView(ui.bar("Calculadora", this::showMenu));

        LinearLayout screen = ui.column();
        screen.setGravity(Gravity.BOTTOM);
        screen.setPadding(ui.dp(24), 0, ui.dp(24), ui.dp(8));
        display = ui.text("0", 48, ui.text);
        display.setGravity(Gravity.END);
        display.setMaxLines(2);
        display.setAutoSizeTextTypeUniformWithConfiguration(20, 56, 2, android.util.TypedValue.COMPLEX_UNIT_SP);
        preview = ui.text("", 22, ui.muted);
        preview.setGravity(Gravity.END);
        screen.addView(display, new LinearLayout.LayoutParams(-1, 0, 1));
        screen.addView(preview);
        page.addView(screen, new LinearLayout.LayoutParams(-1, 0, 2));

        if (Prefs.history(this)) {
            TextView h = ui.text("Historial", 15, ui.accent);
            h.setPadding(ui.dp(24), ui.dp(8), ui.dp(24), ui.dp(8));
            h.setOnClickListener(v -> showHistory());
            page.addView(h);
        }

        String[][] keys = {{"C", "⌫", "%", "÷"}, {"7", "8", "9", "×"}, {"4", "5", "6", "−"},
                {"1", "2", "3", "+"}, {"±", "0", ",", "="}};
        LinearLayout pad = ui.column();
        pad.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(10));
        for (String[] line : keys) {
            LinearLayout row = ui.row();
            for (String label : line) {
                final char key = key(label);
                TextView b = ui.button(label, "÷×−+=".contains(label), v -> press(key));
                b.setTextSize(24);
                b.setPadding(0, 0, 0, 0);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
                p.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
                row.addView(b, p);
            }
            pad.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        page.addView(pad, new LinearLayout.LayoutParams(-1, 0, 5));
        ui.show(this, page);

        if (state != null) for (char c : state.getString("expr", "").toCharArray()) calc.press(c);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Prefs.of(this).getBoolean("rebuild", false)) {
            Prefs.of(this).edit().remove("rebuild").apply();
            recreate();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        String e = calc.expression();
        if (!e.equals("Error") && !e.contains("E")) {
            // Se restaura tecleando: el signo '-' inicial se reintroduce con "0-".
            out.putString("expr", e.startsWith("-") ? "0" + e : e);
        }
    }

    private static char key(String label) {
        switch (label) {
            case "⌫": return 'B';
            case "÷": return '/';
            case "×": return '*';
            case "−": return '-';
            case "±": return 'N';
            case ",": return '.';
            default: return label.charAt(0);
        }
    }

    private static String pretty(String s) {
        return s.replace('*', '×').replace('/', '÷').replace('-', '−').replace('.', ',').replace("E−", "E-");
    }

    private void press(char k) {
        calc.press(k);
        String done = calc.lastOperation();
        if (done != null && Prefs.history(this)) {
            String all = pretty(done) + "\n" + Prefs.of(this).getString("history_text", "");
            String[] lines = all.split("\n");
            StringBuilder kept = new StringBuilder();
            for (int i = 0; i < Math.min(50, lines.length); i++) kept.append(lines[i]).append('\n');
            Prefs.of(this).edit().putString("history_text", kept.toString()).apply();
        }
        refresh();
    }

    private void refresh() {
        display.setText(pretty(calc.expression()));
        String p = calc.preview();
        preview.setText(p.isEmpty() || p.equals(calc.expression()) ? "" : pretty(p));
    }

    private void showHistory() {
        String text = Prefs.of(this).getString("history_text", "");
        new AlertDialog.Builder(this).setTitle("Historial")
                .setMessage(text.isEmpty() ? "Todavía no hay operaciones." : text)
                .setPositiveButton("Cerrar", null)
                .setNeutralButton("Borrar", (d, w) -> Prefs.of(this).edit().remove("history_text").apply())
                .show();
    }
}
