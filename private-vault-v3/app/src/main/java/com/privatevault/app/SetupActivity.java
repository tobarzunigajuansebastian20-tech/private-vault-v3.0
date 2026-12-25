package com.privatevault.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.*;

/** Asistente inicial y pantalla de Personalización. */
public class SetupActivity extends PublicActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        build();
    }

    private void build() {
        ui = Ui.publicStyle(this);
        boolean first = !Prefs.setupDone(this);
        LinearLayout page = ui.padded();
        page.addView(ui.text(first ? "Elige cómo se verá tu app" : "Personalización", 26, ui.text));
        page.addView(ui.heading("¿Qué app quieres ver?"));
        appCard(page, false, "🧮  Calculadora", "Se abre como una calculadora normal");
        appCard(page, true, "📝  Bloc de notas", "Se abre como una app de notas");
        choice(page, "Tema", "theme", new String[] {"Del sistema", "Claro", "Oscuro"}, Prefs.theme(this));
        choice(page, "Color principal", "accent", Ui.ACCENT_NAMES, Prefs.accent(this));
        choice(page, "Color de fondo", "background", Ui.BACKGROUND_NAMES, Prefs.background(this));
        choice(page, "Forma de los botones", "shape", new String[] {"Redondos", "Suaves", "Rectos"}, Prefs.shape(this));
        choice(page, "Tipografía", "font", new String[] {"Moderna", "Clásica", "Monoespaciada"}, Prefs.font(this));
        choice(page, "Diseño", "layout", new String[] {"Relleno", "De líneas"}, Prefs.layout(this));
        choice(page, "Icono y nombre", "icon", IconSwitcher.LABELS, Prefs.icon(this));
        page.addView(ui.text("El cambio de icono puede tardar unos segundos y quitar el acceso directo "
                + "de la pantalla de inicio.", 13, ui.muted));
        String app = Prefs.isNotes(this) ? "Bloc de notas" : "Calculadora";
        page.addView(ui.button((first ? "Empezar con " : "Guardar: ") + app, true, v -> {
            Prefs.of(this).edit().putBoolean("setupDone", true).commit();
            if (first) tutorial();
            else done(false);
        }), Ui.spaced(ui));
        ScrollView scroll = ui.scroll(page);
        ui.show(this, scroll);
    }

    private void appCard(LinearLayout page, boolean notes, String name, String detail) {
        boolean chosen = Prefs.isNotes(this) == notes;
        android.widget.TextView card = ui.button(name + (chosen ? "   ✓" : "") + "\n" + detail, chosen, v -> {
            Prefs.of(this).edit().putBoolean("notes", notes).putInt("icon", notes ? 3 : 1).commit();
            build();
        });
        page.addView(card, Ui.spaced(ui));
    }

    /** Solo se muestra una vez, para no delatar la bóveda a quien mire la app después. */
    private void tutorial() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Cómo funciona")
                .setMessage("1. La app se usa como una " + (Prefs.isNotes(this) ? "app de notas" : "calculadora")
                        + " normal.\n\n2. Para entrar a tu espacio privado: toca ⋮ arriba a la derecha → "
                        + "Funciones avanzadas → Bóveda privada.\n\n3. La primera vez creas una contraseña. "
                        + "Anota en papel el código de recuperación.\n\n4. Importa tus fotos y videos. "
                        + "Mantén presionado uno para moverlo, restaurarlo o eliminarlo.\n\n"
                        + "Este tutorial no volverá a aparecer.")
                .setCancelable(false)
                .setPositiveButton("Entendido", (d, w) -> done(true))
                .show();
    }

    private void done(boolean first) {
        if (first) startActivity(new Intent(this, MainActivity.class));
        IconSwitcher.apply(this, Prefs.icon(this));
        finish();
    }

    private void choice(LinearLayout page, String title, String key, String[] options, int selected) {
        page.addView(ui.heading(title));
        LinearLayout row = ui.row();
        for (int i = 0; i < options.length; i++) {
            final int value = i;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.rightMargin = ui.dp(8);
            row.addView(ui.button(options[i], i == selected, v -> {
                SharedPreferences.Editor e = Prefs.of(this).edit();
                e.putInt(key, value);
                e.apply();
                int y = ((ScrollView) page.getParent()).getScrollY();
                build();
                restore(y);
            }), p);
        }
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(row);
        page.addView(h);
    }

    private void restore(int y) {
        android.view.View root = ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        root.post(() -> root.scrollTo(0, y));
    }
}
