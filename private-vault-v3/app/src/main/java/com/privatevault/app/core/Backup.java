package com.privatevault.app.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.*;

/**
 * Copia de seguridad en un solo archivo, protegida con su propia contraseña para poder
 * abrirla en otro teléfono. Formato: "PVB1", iteraciones, sal y tramas AES-GCM numeradas;
 * una trama vacía marca el final, así que un archivo cortado se detecta.
 */
public final class Backup {
    private static final int FRAME = 256 * 1024;
    private static final int MAGIC = 0x50564231;

    public interface Progress {
        void at(int done, int total);
    }

    public static final class Result {
        public int added, skipped, total;
    }

    private Backup() {}

    private static final class FrameOut extends OutputStream {
        private final DataOutputStream out;
        private final byte[] key;
        private final byte[] buffer = new byte[FRAME];
        private int used;
        private long index;

        FrameOut(DataOutputStream out, byte[] key) {
            this.out = out;
            this.key = key;
        }

        @Override
        public void write(int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            while (len > 0) {
                int n = Math.min(len, FRAME - used);
                System.arraycopy(b, off, buffer, used, n);
                used += n;
                off += n;
                len -= n;
                if (used == FRAME) emit();
            }
        }

        private void emit() throws IOException {
            try {
                byte[] sealed = Crypto.seal(key, Arrays.copyOf(buffer, used), "backup:" + index++);
                out.writeInt(sealed.length);
                out.write(sealed);
                used = 0;
            } catch (GeneralSecurityException e) {
                throw new IOException(e);
            }
        }

        void finish() throws IOException {
            if (used > 0) emit();
            emit(); // trama vacía: fin
            out.flush();
        }
    }

    private static final class FrameIn extends InputStream {
        private final DataInputStream in;
        private final byte[] key;
        private byte[] frame = new byte[0];
        private int at;
        private long index;
        private boolean ended;

        FrameIn(DataInputStream in, byte[] key) {
            this.in = in;
            this.key = key;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (at == frame.length) {
                if (ended) return -1;
                int n = in.readInt();
                if (n < 28 || n > FRAME + 28) throw new IOException("Copia dañada");
                byte[] sealed = new byte[n];
                in.readFully(sealed);
                try {
                    frame = Crypto.open(key, sealed, "backup:" + index++);
                } catch (GeneralSecurityException e) {
                    throw new IOException("Contraseña incorrecta o copia dañada", e);
                }
                at = 0;
                if (frame.length == 0) {
                    ended = true;
                    return -1;
                }
            }
            int n = Math.min(len, frame.length - at);
            System.arraycopy(frame, at, b, off, n);
            at += n;
            return n;
        }
    }

    /** Lee exactamente {@code left} bytes del flujo sin cerrarlo. */
    private static final class Limited extends InputStream {
        private final InputStream in;
        private long left;

        Limited(InputStream in, long left) {
            this.in = in;
            this.left = left;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (left == 0) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0) throw new EOFException("Copia incompleta");
            left -= n;
            return n;
        }
    }

    public static int write(VaultStore store, OutputStream target, char[] password, int iterations,
                            Progress progress) throws IOException, GeneralSecurityException {
        VaultStore.Catalog c = store.load();
        DataOutputStream raw = new DataOutputStream(new BufferedOutputStream(target));
        byte[] salt = Crypto.random(16);
        raw.writeInt(MAGIC);
        raw.writeInt(iterations);
        raw.write(salt);
        FrameOut frames = new FrameOut(raw, Crypto.pbkdf2(password, salt, iterations));
        DataOutputStream out = new DataOutputStream(frames);
        out.writeInt(c.albums.size());
        for (VaultStore.Album a : c.albums) {
            out.writeUTF(a.id);
            out.writeUTF(a.name);
        }
        out.writeInt(c.items.size());
        int done = 0;
        for (VaultStore.Item i : c.items) {
            progress.at(done++, c.items.size());
            out.writeUTF(i.name);
            out.writeUTF(i.mime);
            out.writeUTF(i.albumId);
            out.writeLong(i.added);
            out.writeLong(i.size);
            store.export(i, out);
        }
        out.flush();
        frames.finish();
        return c.items.size();
    }

    /**
     * Con {@code store == null} solo verifica que la copia se puede leer entera. Si no,
     * añade lo que falte; los archivos idénticos que ya estén se omiten.
     */
    public static Result read(VaultStore store, InputStream source, char[] password, Progress progress)
            throws IOException, GeneralSecurityException {
        DataInputStream raw = new DataInputStream(new BufferedInputStream(source));
        if (raw.readInt() != MAGIC) throw new IOException("No es una copia de seguridad");
        int iterations = raw.readInt();
        if (iterations < 1 || iterations > 5_000_000) throw new IOException("Copia dañada");
        byte[] salt = new byte[16];
        raw.readFully(salt);
        FrameIn frames = new FrameIn(raw, Crypto.pbkdf2(password, salt, iterations));
        DataInputStream in = new DataInputStream(frames);

        Map<String, String> albums = new HashMap<>();
        for (int n = in.readInt(); n > 0; n--) {
            String oldId = in.readUTF(), name = in.readUTF();
            if (store == null) continue;
            String id = null;
            for (VaultStore.Album a : store.load().albums) if (a.name.equals(name)) id = a.id;
            albums.put(oldId, id != null ? id : store.createAlbum(name));
        }

        Result result = new Result();
        result.total = in.readInt();
        Set<String> present = new HashSet<>();
        if (store != null) {
            for (VaultStore.Item i : store.load().items) present.add(i.name + Crypto.hex(i.sha256));
        }
        for (int k = 0; k < result.total; k++) {
            progress.at(k, result.total);
            String name = in.readUTF(), mime = in.readUTF(), album = in.readUTF();
            long added = in.readLong(), size = in.readLong();
            Limited body = new Limited(in, size);
            if (store == null) {
                drain(body);
                continue;
            }
            String albumId = albums.containsKey(album) ? albums.get(album) : "";
            VaultStore.Item item = store.add(body, name, mime, albumId, size);
            if (present.add(item.name + Crypto.hex(item.sha256))) {
                store.setAdded(item.id, added);
                result.added++;
            } else {
                store.delete(Collections.singletonList(item.id));
                result.skipped++;
            }
        }
        if (in.read() != -1) throw new IOException("Copia dañada");
        return result;
    }

    private static void drain(InputStream in) throws IOException {
        byte[] b = new byte[FRAME];
        while (in.read(b) >= 0) {
            // solo se comprueba que se puede leer
        }
    }
}
