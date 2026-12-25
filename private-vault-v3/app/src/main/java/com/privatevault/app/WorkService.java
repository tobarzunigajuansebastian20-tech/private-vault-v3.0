package com.privatevault.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/** Mantiene viva la tarea con un aviso discreto, sin nombres de archivos. */
public class WorkService extends Service {
    private static final int ID = 1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            getSystemService(NotificationManager.class).notify(ID, notification());
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification notification() {
        return new Notification.Builder(this, "work")
                .setSmallIcon(R.drawable.fg_util)
                .setContentTitle("Procesando archivos")
                .setProgress(100, Work.percent, false)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("work", "Tareas", NotificationManager.IMPORTANCE_LOW));
        startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        Work.Job job = Work.pending;
        Work.pending = null;
        if (job == null) {
            if (!Work.running) stopSelf();
            return START_NOT_STICKY;
        }
        PowerManager.WakeLock awake = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vault:work");
        awake.acquire(6 * 60 * 60 * 1000L);
        handler.post(refresh);
        new Thread(() -> {
            String result;
            try {
                result = job.run(getApplicationContext());
            } catch (Exception | OutOfMemoryError e) {
                result = "No se pudo completar: " + e.getMessage();
            }
            Work.finish(result);
            handler.post(() -> {
                handler.removeCallbacks(refresh);
                if (awake.isHeld()) awake.release();
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            });
        }).start();
        return START_NOT_STICKY;
    }

    @Override
    public void onTimeout(int startId, int type) {
        stopSelf();
    }
}
