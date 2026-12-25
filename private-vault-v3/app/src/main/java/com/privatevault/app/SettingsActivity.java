package com.privatevault.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.*;

/** Configuración, información y funciones avanzadas. */
public class SettingsActivity extends PublicActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int page = getIntent().getIntExtra("page", 0);
        LinearLayout l = ui.padded();
        if (page == 2) {
            l.addView(ui.text("Información", 26, ui.text));
            l.addView(ui.text("Versión 1.2\n\nTodo se guarda en este dispositivo. La aplicación no tiene "
                    + "permiso de Internet.", 16, ui.text));
        } else if (page == 3) {
            l.addView(ui.text("Funciones avanzadas", 26, ui.text));
            l.addView(ui.button("Bóveda privada", false,
                    v -> startActivity(new Intent(this, AuthActivity.class))), Ui.spaced(ui));
        } else {
            l.addView(ui.text("Configuración", 26, ui.text));
            if (!Prefs.isNotes(this)) {
                Switch s = new Switch(this);
                s.setText("Guardar historial de operaciones");
                s.setTextColor(ui.text);
                s.setChecked(Prefs.history(this));
                s.setOnCheckedChangeListener((b, on) -> {
                    android.content.SharedPreferences.Editor e = Prefs.of(this).edit().putBoolean("history", on);
                    if (!on) e.remove("history_text");
                    e.apply();
                    // La calculadora se reconstruye al volver para mostrar u ocultar el historial.
                    Prefs.of(this).edit().putBoolean("rebuild", true).apply();
                });
                l.addView(s, Ui.spaced(ui));
            } else l.addView(ui.text("Las notas se guardan automáticamente.", 16, ui.muted));
        }
        ui.show(this, ui.scroll(l));
    }
}
