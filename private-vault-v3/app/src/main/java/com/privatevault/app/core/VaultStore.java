package com.privatevault.app.core;

import java.io.*;
import java.security.*;
import java.util.*;

/**
 * Archivos cifrados más un catálogo cifrado (nombres, álbumes, huellas).
 * Cada cambio del catálogo relee el disco bajo un único candado, de modo que una
 * importación en curso y la pantalla nunca se pisan.
 */
public final class VaultStore {
    private static final Object LOCK = new Object();
    private static final Set<String> IN_PROGRESS = Collections.synchronizedSet(new HashSet<String>());

    public static final class Item {
        public String id, name, mime, albumId = "";
        public long size, added;
        public byte[] sha256 = new byte[0];
    }

    public static final class Album {
        public String id, name;
    }

    public static final class Catalog {
        public final List<Item> items = new ArrayList<>();
        public final List<Album> albums = new ArrayList<>();

        public Item item(String id) {
            for (Item i : items) if (i.id.equals(id)) return i;
            return null;
        }

        public List<Item> in(String albumId) {
            List<Item> r = new ArrayList<>();
            for (Item i : items) if (i.albumId.equals(albumId)) r.add(i);
            return r;
        }
    }

    private interface Change {
        void apply(Catalog c) throws IOException;
    }

    private final File dir, index, backup;
    private final byte[] key;

    public VaultStore(File dir, byte[] masterKey) throws IOException {
        this.dir = dir;
        this.key = masterKey.clone();
        this.index = new File(dir, "catalog.bin");
        this.backup = new File(dir, "catalog.bak");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No se pudo crear la carpeta privada");
    }

    private File data(String id) {
        return new File(dir, id + ".enc");
    }

    private File thumb(String id) {
        return new File(dir, id + ".thumb");
    }

    // ---------- catálogo ----------

    public Catalog load() throws IOException {
        synchronized (LOCK) {
            if (!index.exists() && !backup.exists()) return new Catalog();
            try {
                return parse(index);
            } catch (IOException | GeneralSecurityException first) {
                try {
                    return parse(backup);
                } catch (IOException | GeneralSecurityException second) {
                    // Nunca se sustituye por un catálogo vacío: se avisa y no se toca nada.
                    throw new IOException("El catálogo está dañado", second);
                }
            }
        }
    }

    private Catalog parse(File f) throws IOException, GeneralSecurityException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(
                Crypto.open(key, SafeFiles.read(f), "catalog")));
        Catalog c = new Catalog();
        for (int n = in.readInt(); n > 0; n--) {
            Album a = new Album();
            a.id = in.readUTF();
            a.name = in.readUTF();
            c.albums.add(a);
        }
        for (int n = in.readInt(); n > 0; n--) {
            Item i = new Item();
            i.id = in.readUTF();
            i.name = in.readUTF();
            i.mime = in.readUTF();
            i.albumId = in.readUTF();
            i.size = in.readLong();
            i.added = in.readLong();
            i.sha256 = new byte[in.readInt()];
            in.readFully(i.sha256);
            c.items.add(i);
        }
        return c;
    }

    private void change(Change change) throws IOException {
        synchronized (LOCK) {
            Catalog c = load();
            change.apply(c);
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(bytes);
                out.writeInt(c.albums.size());
                for (Album a : c.albums) {
                    out.writeUTF(a.id);
                    out.writeUTF(a.name);
                }
                out.writeInt(c.items.size());
                for (Item i : c.items) {
                    out.writeUTF(i.id);
                    out.writeUTF(i.name);
                    out.writeUTF(i.mime);
                    out.writeUTF(i.albumId);
                    out.writeLong(i.size);
                    out.writeLong(i.added);
                    out.writeInt(i.sha256.length);
                    out.write(i.sha256);
                }
                byte[] sealed = Crypto.seal(key, bytes.toByteArray(), "catalog");
                SafeFiles.write(index, sealed);
                SafeFiles.write(backup, sealed);
            } catch (GeneralSecurityException e) {
                throw new IOException(e);
            }
        }
    }

    // ---------- importación ----------

    /**
     * Cifra a un archivo temporal, lo descifra entero para comprobar la huella y solo
     * entonces lo registra. Si algo falla lanza una excepción y no queda nada a medias.
     * El llamador solo puede borrar el original cuando este método termina bien.
     *
     * @param expectedSize tamaño declarado por el origen, o -1 si se desconoce
     */
    public Item add(InputStream source, String name, String mime, String albumId, long expectedSize)
            throws IOException, GeneralSecurityException {
        final Item item = new Item();
        item.id = Crypto.hex(Crypto.random(16));
        item.name = clip(name);
        item.mime = mime == null ? "application/octet-stream" : mime;
        item.albumId = albumId;
        item.added = System.currentTimeMillis();
        final File part = new File(dir, item.id + ".part");
        IN_PROGRESS.add(part.getName());
        boolean stored = false;
        try {
            MessageDigest written = MessageDigest.getInstance("SHA-256");
            try (FileOutputStream file = new FileOutputStream(part)) {
                BufferedOutputStream out = new BufferedOutputStream(file);
                item.size = ChunkedCipher.encrypt(key, source, out, written);
                out.flush();
                file.getFD().sync();
            }
            if (expectedSize >= 0 && item.size != expectedSize)
                throw new IOException("Se leyó un archivo incompleto");
            item.sha256 = written.digest();
            if (!MessageDigest.isEqual(item.sha256, hashOf(part)))
                throw new IOException("La comprobación de la copia cifrada falló");
            synchronized (LOCK) {
                SafeFiles.move(part, data(item.id));
                change(c -> {
                    if (!hasAlbum(c, item.albumId)) item.albumId = "";
                    c.items.add(item);
                });
            }
            stored = true;
            return item;
        } finally {
            IN_PROGRESS.remove(part.getName());
            if (!stored) part.delete();
        }
    }

    private byte[] hashOf(File encrypted) throws IOException, GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (ChunkedCipher.Reader r = new ChunkedCipher.Reader(key, encrypted)) {
            r.writeTo(new OutputStream() {
                @Override public void write(int b) {}
                @Override public void write(byte[] b, int off, int len) {}
            }, d);
        }
        return d.digest();
    }

    // ---------- lectura ----------

    public ChunkedCipher.Reader open(String id) throws IOException, GeneralSecurityException {
        return new ChunkedCipher.Reader(key, data(id));
    }

    /** Descifra hacia {@code out} y verifica la huella original. */
    public void export(Item item, OutputStream out) throws IOException, GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (ChunkedCipher.Reader r = open(item.id)) {
            r.writeTo(out, d);
        }
        if (item.sha256.length > 0 && !MessageDigest.isEqual(item.sha256, d.digest()))
            throw new IOException("El archivo no coincide con el original");
    }

    public void setThumbnail(String id, byte[] jpeg) throws IOException, GeneralSecurityException {
        SafeFiles.write(thumb(id), Crypto.seal(key, jpeg, "thumb:" + id));
    }

    public byte[] thumbnail(String id) {
        try {
            return Crypto.open(key, SafeFiles.read(thumb(id)), "thumb:" + id);
        } catch (IOException | GeneralSecurityException e) {
            return null;
        }
    }

    // ---------- organización ----------

    public String createAlbum(String name) throws IOException {
        final Album a = new Album();
        a.id = Crypto.hex(Crypto.random(8));
        a.name = clip(name);
        change(c -> c.albums.add(a));
        return a.id;
    }

    public void renameAlbum(String id, String name) throws IOException {
        change(c -> {
            for (Album a : c.albums) if (a.id.equals(id)) a.name = clip(name);
        });
    }

    /** Los archivos del álbum pasan a la raíz; no se borran. */
    public void deleteAlbum(String id) throws IOException {
        change(c -> {
            for (Item i : c.items) if (i.albumId.equals(id)) i.albumId = "";
            c.albums.removeIf(a -> a.id.equals(id));
        });
    }

    /** Conserva la fecha original al restaurar una copia. */
    public void setAdded(String id, long added) throws IOException {
        change(c -> {
            Item i = c.item(id);
            if (i != null) i.added = added;
        });
    }

    public void move(Collection<String> ids, String albumId) throws IOException {
        change(c -> {
            if (!hasAlbum(c, albumId)) throw new IOException("El álbum ya no existe");
            for (Item i : c.items) if (ids.contains(i.id)) i.albumId = albumId;
        });
    }

    public void delete(Collection<String> ids) throws IOException {
        synchronized (LOCK) {
            // Marcar primero: si se cierra a mitad, no reaparecen como "recuperados".
            for (String id : ids) if (data(id).exists()) SafeFiles.move(data(id), new File(dir, id + ".del"));
            change(c -> c.items.removeIf(i -> ids.contains(i.id)));
            for (String id : ids) {
                new File(dir, id + ".del").delete();
                thumb(id).delete();
            }
        }
    }

    /**
     * Tras un cierre inesperado: borra temporales, termina borrados a medias y vuelve a
     * registrar archivos cifrados completos que no llegaron al catálogo.
     */
    public int repair() throws IOException {
        synchronized (LOCK) {
            Catalog current = load();
            File[] files = dir.listFiles();
            if (files == null) return 0;
            final List<Item> found = new ArrayList<>();
            for (File f : files) {
                String n = f.getName();
                if (n.endsWith(".part") && !IN_PROGRESS.contains(n)) f.delete();
                else if (n.endsWith(".del")) {
                    String id = n.substring(0, n.length() - 4);
                    if (current.item(id) == null) f.delete();
                    else SafeFiles.move(f, data(id)); // el borrado no llegó al catálogo
                } else if (n.endsWith(".enc")) {
                    String id = n.substring(0, n.length() - 4);
                    if (current.item(id) != null) continue;
                    try (ChunkedCipher.Reader r = open(id)) {
                        Item i = new Item();
                        i.id = id;
                        i.size = r.size();
                        i.added = f.lastModified();
                        byte[] head = new byte[12];
                        r.readAt(0, head, 0, head.length);
                        i.mime = sniff(head);
                        i.name = "recuperado-" + id.substring(0, 6) + extension(i.mime);
                        found.add(i);
                    } catch (GeneralSecurityException | IOException ignored) {
                        // no es legible con esta clave: se conserva tal cual
                    }
                }
            }
            if (!found.isEmpty()) change(c -> c.items.addAll(found));
            return found.size();
        }
    }

    public long usedBytes() {
        long total = 0;
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) total += f.length();
        return total;
    }

    private static boolean hasAlbum(Catalog c, String id) {
        if (id.isEmpty()) return true;
        for (Album a : c.albums) if (a.id.equals(id)) return true;
        return false;
    }

    private static String clip(String s) {
        if (s == null || s.trim().isEmpty()) return "sin nombre";
        s = s.trim().replaceAll("[/\\\\]", "_");
        return s.length() > 150 ? s.substring(s.length() - 150) : s;
    }

    static String sniff(byte[] h) {
        if ((h[0] & 0xff) == 0xff && (h[1] & 0xff) == 0xd8) return "image/jpeg";
        if ((h[0] & 0xff) == 0x89 && h[1] == 'P') return "image/png";
        if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F') return "image/gif";
        if (h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p')
            return h[8] == 'h' ? "image/heic" : "video/mp4";
        return "application/octet-stream";
    }

    private static String extension(String mime) {
        switch (mime) {
            case "image/jpeg": return ".jpg";
            case "image/png": return ".png";
            case "image/gif": return ".gif";
            case "image/heic": return ".heic";
            case "video/mp4": return ".mp4";
            default: return ".bin";
        }
    }
}
