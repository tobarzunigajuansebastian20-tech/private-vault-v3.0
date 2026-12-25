package com.privatevault.app.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * Archivo cifrado por bloques, para manejar vídeos grandes sin cargarlos en memoria
 * y poder saltar a cualquier punto sin escribir nada descifrado en disco.
 *
 * Formato: "PVF1" + sal(16) + bloques. Cada bloque: AES-GCM(256 KiB) + etiqueta(16).
 * La clave de cada archivo es HMAC(claveMaestra, sal), así que el nonce puede ser el
 * número de bloque. El número y la marca de último bloque van autenticados: se detectan
 * cortes, reordenaciones y modificaciones.
 */
public final class ChunkedCipher {
    public static final int CHUNK = 256 * 1024;
    private static final int TAG = 16;
    private static final int HEADER = 20;
    private static final byte[] MAGIC = {'P', 'V', 'F', '1'};

    private ChunkedCipher() {}

    private static Cipher cipher(int mode, SecretKeySpec key, long index, boolean last)
            throws GeneralSecurityException {
        byte[] nonce = ByteBuffer.allocate(12).putInt(0).putLong(index).array();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, key, new GCMParameterSpec(128, nonce));
        c.updateAAD(ByteBuffer.allocate(9).putLong(index).put((byte) (last ? 1 : 0)).array());
        return c;
    }

    private static int fill(InputStream in, byte[] buf) throws IOException {
        int n = 0;
        while (n < buf.length) {
            int r = in.read(buf, n, buf.length - n);
            if (r < 0) break;
            n += r;
        }
        return n;
    }

    /** Cifra {@code in} hacia {@code out}. Devuelve el número de bytes originales. */
    public static long encrypt(byte[] master, InputStream in, OutputStream out, MessageDigest digest)
            throws IOException, GeneralSecurityException {
        byte[] salt = Crypto.random(16);
        SecretKeySpec key = new SecretKeySpec(Crypto.hmac(master, salt), "AES");
        out.write(MAGIC);
        out.write(salt);
        byte[] current = new byte[CHUNK], next = new byte[CHUNK];
        int len = fill(in, current);
        long total = 0, index = 0;
        while (true) {
            int nextLen = len == CHUNK ? fill(in, next) : 0;
            boolean last = nextLen == 0;
            if (digest != null) digest.update(current, 0, len);
            out.write(cipher(Cipher.ENCRYPT_MODE, key, index++, last).doFinal(current, 0, len));
            total += len;
            if (last) return total;
            byte[] t = current;
            current = next;
            next = t;
            len = nextLen;
        }
    }

    /** Lectura con acceso aleatorio. */
    public static final class Reader implements Closeable {
        private final RandomAccessFile file;
        private final SecretKeySpec key;
        private final long chunks, size;
        private long cachedIndex = -1;
        private byte[] cached;

        public Reader(byte[] master, File source) throws IOException, GeneralSecurityException {
            file = new RandomAccessFile(source, "r");
            boolean ok = false;
            try {
                byte[] header = new byte[HEADER];
                file.readFully(header);
                if (!Arrays.equals(Arrays.copyOf(header, 4), MAGIC)) throw new IOException("Formato no reconocido");
                key = new SecretKeySpec(Crypto.hmac(master, Arrays.copyOfRange(header, 4, HEADER)), "AES");
                long body = file.length() - HEADER;
                if (body < TAG) throw new IOException("Archivo incompleto");
                chunks = (body + CHUNK + TAG - 1) / (CHUNK + TAG);
                size = body - chunks * TAG;
                chunk(chunks - 1); // comprueba que el final esté intacto
                ok = true;
            } finally {
                if (!ok) file.close();
            }
        }

        public long size() {
            return size;
        }

        private byte[] chunk(long index) throws IOException, GeneralSecurityException {
            if (index == cachedIndex) return cached;
            long start = HEADER + index * (CHUNK + TAG);
            int len = (int) Math.min(CHUNK + TAG, file.length() - start);
            byte[] data = new byte[len];
            file.seek(start);
            file.readFully(data);
            cached = cipher(Cipher.DECRYPT_MODE, key, index, index == chunks - 1).doFinal(data);
            cachedIndex = index;
            return cached;
        }

        /** Devuelve -1 al llegar al final. */
        public synchronized int readAt(long position, byte[] buffer, int offset, int length) throws IOException {
            if (position >= size) return -1;
            try {
                byte[] c = chunk(position / CHUNK);
                int from = (int) (position % CHUNK);
                int n = Math.min(length, c.length - from);
                System.arraycopy(c, from, buffer, offset, n);
                return n;
            } catch (GeneralSecurityException e) {
                throw new IOException("Archivo dañado o alterado", e);
            }
        }

        public void writeTo(OutputStream out, MessageDigest digest) throws IOException {
            byte[] buf = new byte[CHUNK];
            long pos = 0;
            int n;
            while ((n = readAt(pos, buf, 0, buf.length)) > 0) {
                out.write(buf, 0, n);
                if (digest != null) digest.update(buf, 0, n);
                pos += n;
            }
        }

        @Override
        public void close() throws IOException {
            file.close();
        }
    }
}
