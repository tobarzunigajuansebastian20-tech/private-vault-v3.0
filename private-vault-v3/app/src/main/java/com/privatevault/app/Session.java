package com.privatevault.app;

import android.os.SystemClock;
import com.privatevault.app.core.VaultStore;

/** La clave descifrada solo existe en memoria, mientras la sesión está abierta. */
final class Session {
    private static VaultStore store;
    private static byte[] key;
    private static long lastUse;
    /** true si la sesión abierta es la bóveda señuelo. */
    static boolean decoy;
    /** true mientras está abierto el selector de archivos o un diálogo del sistema. */
    static boolean external;

    private Session() {}

    static void open(VaultStore s, byte[] masterKey, boolean isDecoy) {
        decoy = isDecoy;
        store = s;
        key = masterKey;
        external = false;
        touch();
    }

    static void touch() {
        lastUse = SystemClock.elapsedRealtime();
    }

    static void lock() {
        if (key != null) java.util.Arrays.fill(key, (byte) 0);
        key = null;
        store = null;
        external = false;
    }

    /** Devuelve null si está bloqueada o ha caducado. */
    static VaultStore store(int timeoutSeconds) {
        long limit = external ? 300_000L : timeoutSeconds * 1000L;
        if (store != null && SystemClock.elapsedRealtime() - lastUse > limit) lock();
        return store;
    }

    static byte[] key() {
        return key;
    }
}
