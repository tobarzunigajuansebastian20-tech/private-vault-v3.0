package com.privatevault.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import com.privatevault.app.core.VaultStore;

/** Pantallas privadas: sin capturas, sin vista en recientes y con bloqueo por inactividad. */
abstract class VaultBaseActivity extends Activity {
    protected Ui ui;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (ensureOpen()) handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ui = Ui.vault(this);
    }

    protected VaultStore store() {
        return Session.store(Prefs.lockSeconds(this));
    }

    protected boolean ensureOpen() {
        if (store() != null) return true;
        finish();
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!ensureOpen()) return;
        Session.external = false;
        Session.touch();
        handler.postDelayed(watch, 1000);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(watch);
        super.onPause();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (store() != null) Session.touch();
    }
}
