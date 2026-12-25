package com.privatevault.app;

import android.content.Context;
import com.privatevault.app.core.KeyVault;
import java.io.File;
import java.text.DateFormat;
import java.util.Date;

/** Rutas de la bóveda real y la señuelo, y registro de accesos. */
final class Vaults {
    private Vaults() {}

    private static File root(Context c, boolean decoy) {
        File f = decoy ? new File(c.getFilesDir(), "decoy") : c.getFilesDir();
        f.mkdirs();
        return f;
    }

    static KeyVault keys(Context c, boolean decoy) {
        return new KeyVault(root(c, decoy));
    }

    static File data(Context c, boolean decoy) {
        return new File(root(c, decoy), "vault");
    }

    static void removeDecoy(Context c) {
        delete(new File(c.getFilesDir(), "decoy"));
    }

    private static void delete(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File child : children) delete(child);
        f.delete();
    }

    static void log(Context c, String event) {
        String line = DateFormat.getDateTimeInstance().format(new Date()) + "  " + event;
        String[] all = (line + "\n" + Prefs.of(c).getString("log", "")).split("\n");
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < Math.min(100, all.length); i++) kept.append(all[i]).append('\n');
        Prefs.of(c).edit().putString("log", kept.toString())
                .putInt("unseen", Prefs.of(c).getInt("unseen", 0) + 1).apply();
    }
}
