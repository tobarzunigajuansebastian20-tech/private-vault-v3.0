package com.privatevault.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;

/** Base de la app visible: tema elegido y menú de tres puntos. */
abstract class PublicActivity extends Activity {
    protected Ui ui;
    private String appliedStyle;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(Ui.isDark(this) ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(state);
        ui = Ui.publicStyle(this);
        appliedStyle = style();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Session.lock(); // estando en la app pública, la bóveda está cerrada
        if (!(this instanceof SetupActivity) && !style().equals(appliedStyle)) {
            if (this instanceof CalculatorActivity || this instanceof NotesActivity) {
                startActivity(new Intent(this, MainActivity.class));
                finish();
            } else recreate();
        }
    }

    private String style() {
        return Prefs.theme(this) + "," + Prefs.accent(this) + "," + Prefs.background(this) + ","
                + Prefs.shape(this) + "," + Prefs.font(this) + "," + Prefs.layout(this) + "," + Prefs.isNotes(this);
    }

    void showMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        String[] entries = {"Configuración", "Personalización", "Información", "Funciones avanzadas"};
        for (int i = 0; i < entries.length; i++) m.getMenu().add(Menu.NONE, i, i, entries[i]);
        m.setOnMenuItemClickListener(item -> {
            Intent in = new Intent(this, item.getItemId() == 1 ? SetupActivity.class : SettingsActivity.class);
            in.putExtra("page", item.getItemId());
            startActivity(in);
            return true;
        });
        m.show();
    }
}
