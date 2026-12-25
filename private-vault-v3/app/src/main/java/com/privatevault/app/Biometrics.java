package com.privatevault.app;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.widget.Toast;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * La clave maestra se envuelve con una clave del Android Keystore que solo funciona tras
 * una autenticación biométrica fuerte y se invalida si se registra una huella nueva.
 */
final class Biometrics {
    private static final String ALIAS = "vault_biometric";

    interface Done {
        void with(byte[] result);
    }

    private Biometrics() {}

    static boolean available(Context c) {
        BiometricManager m = c.getSystemService(BiometricManager.class);
        return m != null && m.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                == BiometricManager.BIOMETRIC_SUCCESS;
    }

    static boolean enabled(Context c) {
        return Prefs.of(c).contains("bio");
    }

    static void disable(Context c) {
        Prefs.of(c).edit().remove("bio").remove("bioIv").apply();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            ks.deleteEntry(ALIAS);
        } catch (Exception ignored) {
            // sin clave que borrar
        }
    }

    static void enable(Activity a, byte[] masterKey, Runnable ok) {
        try {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build());
            SecretKey key = g.generateKey();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key);
            byte[] copy = masterKey.clone();
            prompt(a, c, cipher -> {
                try {
                    Prefs.of(a).edit()
                            .putString("bio", Base64.encodeToString(cipher.doFinal(copy), Base64.NO_WRAP))
                            .putString("bioIv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                            .apply();
                    ok.run();
                } catch (Exception e) {
                    fail(a);
                }
            });
        } catch (Exception e) {
            fail(a);
        }
    }

    static void unlock(Activity a, Done done) {
        try {
            SharedPreferences p = Prefs.of(a);
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, (SecretKey) ks.getKey(ALIAS, null),
                    new GCMParameterSpec(128, Base64.decode(p.getString("bioIv", ""), Base64.NO_WRAP)));
            prompt(a, c, cipher -> {
                try {
                    done.with(cipher.doFinal(Base64.decode(p.getString("bio", ""), Base64.NO_WRAP)));
                } catch (Exception e) {
                    fail(a);
                }
            });
        } catch (Exception e) {
            disable(a); // las huellas cambiaron: hay que volver a activarlo con la contraseña
            fail(a);
        }
    }

    private interface Ready {
        void use(Cipher c);
    }

    private static void prompt(Activity a, Cipher cipher, Ready ready) {
        new BiometricPrompt.Builder(a)
                .setTitle("Confirma tu identidad")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton("Usar contraseña", a.getMainExecutor(), (d, w) -> {})
                .build()
                .authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(),
                        a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                            @Override
                            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                                ready.use(r.getCryptoObject().getCipher());
                            }
                        });
    }

    private static void fail(Context c) {
        Toast.makeText(c, "No se pudo usar la biometría. Entra con tu contraseña.", Toast.LENGTH_LONG).show();
    }
}
