package com.privatevault.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.*;
import com.privatevault.app.core.KeyVault;
import com.privatevault.app.core.VaultStore;
import java.util.Arrays;

/** Crear contraseña, desbloquear, recuperar o cambiar (extra "change"). */
public class AuthActivity extends Activity {
    static final int MIN_LENGTH = 8;
    private Ui ui;
    private KeyVault keys;
    private TextView message;
    private boolean busy, decoy;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ui = Ui.vault(this);
        decoy = getIntent().getBooleanExtra("change", false) && Session.decoy;
        keys = Vaults.keys(this, decoy);
        if (getIntent().getBooleanExtra("change", false)) {
            if (Session.key() == null) finish();
            else newPassword("Cambiar contraseña", Session.key().clone());
        } else if (!keys.exists()) newPassword("Crea tu contraseña", null);
        else unlockScreen(true);
    }

    private LinearLayout page(String title) {
        LinearLayout l = ui.padded();
        l.addView(ui.text("🔒", 40, ui.accent));
        l.addView(ui.text(title, 26, ui.text));
        message = ui.text("", 15, 0xFFFFB4A9);
        ui.show(this, ui.scroll(l));
        return l;
    }

    private void unlockScreen(boolean offerBiometrics) {
        LinearLayout l = page("Bóveda privada");
        EditText pass = ui.field("Contraseña", true);
        l.addView(pass);
        l.addView(message);
        l.addView(ui.button("Desbloquear", true, v -> {
            long wait = waitSeconds();
            if (wait > 0) {
                message.setText("Demasiados intentos. Espera " + wait + " s.");
                return;
            }
            char[] p = chars(pass);
            work(() -> {
                try {
                    try {
                        return new Object[] {keys.unlock(p), false};
                    } catch (Exception wrong) {
                        KeyVault other = Vaults.keys(this, true);
                        if (!other.exists()) throw wrong;
                        return new Object[] {other.unlock(p), true};
                    }
                } finally {
                    Arrays.fill(p, '\0');
                }
            }, result -> {
                Object[] r = (Object[]) result;
                Prefs.of(this).edit().remove("fails").remove("retryAt").apply();
                decoy = (Boolean) r[1];
                if (decoy) Vaults.log(this, "Se abrió la bóveda señuelo");
                enter((byte[]) r[0]);
            }, () -> {
                int fails = Prefs.of(this).getInt("fails", 0) + 1;
                long delay = fails < 5 ? 0 : Math.min(900, 30L << Math.min(fails - 5, 5));
                Prefs.of(this).edit().putInt("fails", fails)
                        .putLong("retryAt", System.currentTimeMillis() + delay * 1000).apply();
                Vaults.log(this, "Contraseña incorrecta");
                message.setText("Contraseña incorrecta.");
            });
        }), Ui.spaced(ui));
        if (Biometrics.enabled(this)) {
            l.addView(ui.button("Usar huella o rostro", false, v -> Biometrics.unlock(this, this::enter)),
                    Ui.spaced(ui));
            if (offerBiometrics) l.post(() -> Biometrics.unlock(this, this::enter));
        }
        l.addView(ui.button("He olvidado la contraseña", false, v -> recoverScreen()), Ui.spaced(ui));
    }

    private long waitSeconds() {
        long ms = Prefs.of(this).getLong("retryAt", 0) - System.currentTimeMillis();
        return ms <= 0 ? 0 : (ms + 999) / 1000;
    }

    private void recoverScreen() {
        LinearLayout l = page("Recuperar acceso");
        l.addView(ui.text("Escribe el código de recuperación que guardaste.", 15, ui.muted));
        EditText code = ui.field("XXXX-XXXX-XXXX-XXXX-XXXX-XXXX", false);
        l.addView(code);
        l.addView(message);
        l.addView(ui.button("Continuar", true, v -> {
            String typed = code.getText().toString();
            work(() -> {
                try {
                    return new Object[] {keys.recover(typed), false};
                } catch (Exception wrong) {
                    KeyVault other = Vaults.keys(this, true);
                    if (!other.exists()) throw wrong;
                    return new Object[] {other.recover(typed), true};
                }
            }, result -> {
                Object[] r = (Object[]) result;
                decoy = (Boolean) r[1];
                keys = Vaults.keys(this, decoy);
                newPassword("Nueva contraseña", (byte[]) r[0]);
            }, () -> {
                Vaults.log(this, "Código de recuperación incorrecto");
                message.setText("Ese código no es válido.");
            });
        }), Ui.spaced(ui));
        l.addView(ui.button("Volver", false, v -> unlockScreen(false)), Ui.spaced(ui));
    }

    /** master == null: bóveda nueva. */
    private void newPassword(String title, byte[] master) {
        LinearLayout l = page(title);
        l.addView(ui.text("Mínimo " + MIN_LENGTH + " caracteres. Una frase larga es mejor que un PIN.",
                15, ui.muted));
        EditText a = ui.field("Contraseña", true), b = ui.field("Repítela", true);
        l.addView(a);
        l.addView(b);
        l.addView(message);
        l.addView(ui.button("Guardar", true, v -> {
            char[] p = chars(a), again = chars(b);
            if (p.length < MIN_LENGTH || !Arrays.equals(p, again)) {
                message.setText(p.length < MIN_LENGTH ? "Es demasiado corta." : "No coinciden.");
                return;
            }
            work(() -> {
                try {
                    // La contraseña real y la señuelo no pueden coincidir.
                    KeyVault other = Vaults.keys(this, !decoy);
                    if (other.exists()) {
                        boolean same = true;
                        try {
                            other.unlock(p);
                        } catch (Exception different) {
                            same = false;
                        }
                        if (same) throw new IllegalStateException();
                    }
                    if (master == null) {
                        KeyVault.Created c = keys.create(p);
                        return new Object[] {c.masterKey, c.recoveryCode};
                    }
                    return new Object[] {master, keys.reset(master, p)};
                } finally {
                    Arrays.fill(p, '\0');
                    Arrays.fill(again, '\0');
                }
            }, result -> {
                Object[] r = (Object[]) result;
                showCode((byte[]) r[0], (String) r[1]);
            }, () -> message.setText("No se pudo guardar. Prueba con otra contraseña."));
        }), Ui.spaced(ui));
    }

    private void showCode(byte[] key, String code) {
        Prefs.of(this).edit().remove("fails").remove("retryAt").apply();
        LinearLayout l = page("Código de recuperación");
        l.addView(ui.text("Apúntalo en papel. Es la única forma de entrar si olvidas la contraseña y no se "
                + "volverá a mostrar. El código anterior, si existía, ya no sirve.", 15, ui.muted));
        TextView c = ui.text(code, 22, ui.accent);
        c.setTextIsSelectable(true);
        l.addView(c);
        l.addView(ui.button("Ya lo he guardado", true, v -> {
            if (getIntent().getBooleanExtra("change", false)) finish();
            else enter(key);
        }), Ui.spaced(ui));
    }

    private void enter(byte[] key) {
        try {
            VaultStore store = new VaultStore(Vaults.data(this, decoy), key);
            Session.open(store, key, decoy);
            startActivity(new Intent(this, VaultActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        } catch (Exception e) {
            new AlertDialog.Builder(this).setMessage("No se pudo abrir la bóveda: " + e.getMessage())
                    .setPositiveButton("Cerrar", null).show();
        }
    }

    private static char[] chars(EditText e) {
        char[] c = new char[e.length()];
        e.getText().getChars(0, c.length, c, 0);
        return c;
    }

    private interface Job {
        Object run() throws Exception;
    }

    private interface Ok {
        void with(Object o);
    }

    /** La derivación de la clave tarda a propósito: fuera del hilo de la interfaz. */
    private void work(Job job, Ok ok, Runnable failed) {
        if (busy) return;
        busy = true;
        message.setText("Comprobando…");
        new Thread(() -> {
            Object result = null;
            try {
                result = job.run();
            } catch (Exception e) {
                // se trata como fallo
            }
            Object r = result;
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                message.setText("");
                if (r != null) ok.with(r);
                else failed.run();
            });
        }).start();
    }
}
