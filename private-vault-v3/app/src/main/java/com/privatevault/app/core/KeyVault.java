package com.privatevault.app.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/**
 * La contraseña nunca se guarda. Una clave maestra aleatoria cifra los archivos y se
 * guarda envuelta dos veces: con la contraseña y con el código de recuperación.
 * Cambiar la contraseña no obliga a volver a cifrar los archivos.
 */
public final class KeyVault {
    public static final int DEFAULT_ITERATIONS = 600_000;
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final File file;
    private final int iterations;

    public KeyVault(File dir) {
        this(dir, DEFAULT_ITERATIONS);
    }

    public KeyVault(File dir, int iterations) {
        this.file = new File(dir, "keys.bin");
        this.iterations = iterations;
    }

    public boolean exists() {
        return file.exists();
    }

    public static final class Created {
        public final byte[] masterKey;
        public final String recoveryCode;

        Created(byte[] k, String c) {
            masterKey = k;
            recoveryCode = c;
        }
    }

    public Created create(char[] password) throws IOException, GeneralSecurityException {
        if (exists()) throw new IOException("La bóveda ya existe");
        byte[] master = Crypto.random(Crypto.KEY_LEN);
        String code = newCode();
        save(master, password, code);
        return new Created(master, code);
    }

    /** Sustituye contraseña y código de recuperación; devuelve el código nuevo. */
    public String reset(byte[] master, char[] newPassword) throws IOException, GeneralSecurityException {
        String code = newCode();
        save(master, newPassword, code);
        return code;
    }

    public byte[] unlock(char[] password) throws IOException, GeneralSecurityException {
        try (DataInputStream in = input()) {
            int it = in.readInt();
            byte[] salt = block(in);
            byte[] wrapped = block(in);
            return Crypto.open(Crypto.pbkdf2(password, salt, it), wrapped, "password");
        }
    }

    public byte[] recover(String code) throws IOException, GeneralSecurityException {
        try (DataInputStream in = input()) {
            in.readInt();
            block(in);
            block(in);
            byte[] salt = block(in);
            byte[] wrapped = block(in);
            return Crypto.open(Crypto.hmac(salt, normalize(code)), wrapped, "recovery");
        }
    }

    private void save(byte[] master, char[] password, String code) throws IOException, GeneralSecurityException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        byte[] salt = Crypto.random(16), recoverySalt = Crypto.random(32);
        out.writeInt(iterations);
        block(out, salt);
        block(out, Crypto.seal(Crypto.pbkdf2(password, salt, iterations), master, "password"));
        block(out, recoverySalt);
        block(out, Crypto.seal(Crypto.hmac(recoverySalt, normalize(code)), master, "recovery"));
        SafeFiles.write(file, bytes.toByteArray());
    }

    private DataInputStream input() throws IOException {
        return new DataInputStream(new ByteArrayInputStream(SafeFiles.read(file)));
    }

    private static void block(DataOutputStream out, byte[] b) throws IOException {
        out.writeInt(b.length);
        out.write(b);
    }

    private static byte[] block(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 4096) throw new IOException("Fichero de claves dañado");
        byte[] b = new byte[n];
        in.readFully(b);
        return b;
    }

    private static byte[] normalize(String code) {
        return code.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "")
                .getBytes(StandardCharsets.US_ASCII);
    }

    /** 24 caracteres de un alfabeto de 32: 120 bits. */
    private static String newCode() {
        byte[] r = Crypto.random(24);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < r.length; i++) {
            if (i > 0 && i % 4 == 0) s.append('-');
            s.append(ALPHABET.charAt(r[i] & 31));
        }
        return s.toString();
    }
}
