package com.privatevault.app;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    private Prefs() {}

    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static boolean setupDone(Context c) { return of(c).getBoolean("setupDone", false); }
    static boolean isNotes(Context c) { return of(c).getBoolean("notes", false); }
    /** 0 sistema, 1 claro, 2 oscuro */
    static int theme(Context c) { return of(c).getInt("theme", 0); }
    static int accent(Context c) { return of(c).getInt("accent", 0); }
    static int background(Context c) { return of(c).getInt("background", 0); }
    static int shape(Context c) { return of(c).getInt("shape", 0); }
    static int font(Context c) { return of(c).getInt("font", 0); }
    static int layout(Context c) { return of(c).getInt("layout", 0); }
    static int icon(Context c) { return of(c).getInt("icon", 0); }
    static boolean history(Context c) { return of(c).getBoolean("history", true); }
    static int lockSeconds(Context c) { return of(c).getInt("lockSeconds", 60); }
}
