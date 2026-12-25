package com.privatevault.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Puerta de entrada sin interfaz: abre el asistente o la app elegida. */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Class<?> next = !Prefs.setupDone(this) ? SetupActivity.class
                : Prefs.isNotes(this) ? NotesActivity.class : CalculatorActivity.class;
        startActivity(new Intent(this, next));
        finish();
    }
}
