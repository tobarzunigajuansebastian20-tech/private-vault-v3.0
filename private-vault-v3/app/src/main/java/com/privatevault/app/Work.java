package com.privatevault.app;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;

/** Una sola tarea larga a la vez (importar o copiar), ajena a las pantallas. */
final class Work {
    interface Job {
        /** Devuelve el texto del resultado. */
        String run(Context app) throws Exception;
    }

    static volatile boolean running;
    static volatile String status = "";
    static volatile int percent;
    /** Carpeta de la bóveda a la que pertenece: el resultado no se muestra en otra. */
    static String owner = "";
    static String report;
    static final List<Uri> deletable = new ArrayList<>();
    static Runnable listener;
    static Job pending;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Work() {}

    static void start(Context context, String vault, List<Uri> uris, boolean writing, Job job) {
        if (running) return;
        running = true;
        owner = vault;
        report = null;
        status = "Preparando…";
        percent = 0;
        deletable.clear();
        pending = job;
        Intent i = new Intent(context, WorkService.class);
        // Traspasa al servicio el permiso de lectura, aunque la pantalla se cierre.
        if (!uris.isEmpty()) {
            android.content.ClipData clip = android.content.ClipData.newRawUri("", uris.get(0));
            for (int k = 1; k < uris.size(); k++) clip.addItem(new android.content.ClipData.Item(uris.get(k)));
            i.setClipData(clip);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | (writing ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : 0));
        }
        try {
            context.startForegroundService(i);
        } catch (RuntimeException e) {
            running = false;
            pending = null;
            report = "Android no permitió iniciar la tarea. No se ha cambiado nada.";
            notifyScreen();
        }
    }

    static void progress(String text, int value) {
        status = text;
        percent = value;
        MAIN.post(Work::notifyScreen);
    }

    static void finish(String text) {
        MAIN.post(() -> {
            running = false;
            report = text;
            notifyScreen();
        });
    }

    private static void notifyScreen() {
        if (listener != null) listener.run();
    }
}
