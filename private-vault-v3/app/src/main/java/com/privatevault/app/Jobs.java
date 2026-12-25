package com.privatevault.app;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import com.privatevault.app.core.Backup;
import com.privatevault.app.core.KeyVault;
import com.privatevault.app.core.VaultStore;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Las tareas largas: importar, crear una copia y restaurarla. */
final class Jobs {
    private Jobs() {}

    /** Un original solo se ofrece para borrar después de verificar su copia cifrada. */
    static Work.Job importFiles(VaultStore store, List<Uri> sources, String albumId) {
        return app -> {
            int ok = 0;
            List<String> failed = new ArrayList<>();
            List<Uri> originals = new ArrayList<>();
            ContentResolver r = app.getContentResolver();
            for (int n = 0; n < sources.size(); n++) {
                Uri uri = sources.get(n);
                String name = "archivo";
                try {
                    long size = -1;
                    try (Cursor c = r.query(uri,
                            new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
                        if (c != null && c.moveToFirst()) {
                            if (!c.isNull(0)) name = c.getString(0);
                            if (!c.isNull(1)) size = c.getLong(1);
                        }
                    }
                    String label = "Cifrando " + (n + 1) + " de " + sources.size();
                    int base = n * 100 / sources.size();
                    Work.progress(label, base);
                    VaultStore.Item item;
                    InputStream opened = r.openInputStream(uri);
                    if (opened == null) throw new IOException("No se puede leer");
                    try (InputStream in = counting(opened, size, label, base, 100 / sources.size())) {
                        item = store.add(in, name, r.getType(uri), albumId, size);
                    }
                    ok++;
                    Thumbnails.create(store, item);
                    Uri media = mediaUri(app, uri);
                    if (media != null) originals.add(media);
                } catch (Exception | OutOfMemoryError e) {
                    failed.add(name);
                }
            }
            StringBuilder text = new StringBuilder("Guardados y verificados: " + ok + " de " + sources.size());
            if (!failed.isEmpty()) {
                text.append("\n\nNo se importaron (los originales siguen intactos):");
                for (String f : failed) text.append("\n• ").append(f);
            }
            if (originals.size() < ok) {
                text.append("\n\nAlgunos originales no se pueden borrar desde aquí; bórralos a mano si quieres.");
            }
            Work.deletable.addAll(originals);
            return text.toString();
        };
    }

    private static InputStream counting(InputStream in, long size, String label, int base, int span) {
        return new FilterInputStream(in) {
            private long total;
            private int shown = -1;

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                if (n > 0 && size > 0) {
                    total += n;
                    int value = base + (int) (span * total / size);
                    if (value != shown) {
                        shown = value;
                        Work.progress(label, value);
                    }
                }
                return n;
            }
        };
    }

    /** Escribe la copia y la vuelve a leer entera antes de darla por buena. */
    static Work.Job backup(VaultStore store, Uri target, char[] password) {
        return app -> {
            ContentResolver r = app.getContentResolver();
            try {
                int count;
                try (OutputStream out = r.openOutputStream(target, "wt")) {
                    if (out == null) throw new IOException("No se puede escribir");
                    count = Backup.write(store, out, password, KeyVault.DEFAULT_ITERATIONS,
                            (d, t) -> Work.progress("Copiando " + (d + 1) + " de " + t, d * 50 / t));
                }
                try (InputStream in = r.openInputStream(target)) {
                    if (in == null) throw new IOException("No se puede verificar");
                    Backup.read(null, in, password,
                            (d, t) -> Work.progress("Verificando " + (d + 1) + " de " + t, 50 + d * 50 / t));
                }
                return "Copia creada y verificada: " + count + " archivos.\n\nGuárdala fuera del teléfono. "
                        + "Sin su contraseña no se puede abrir.";
            } catch (Exception | OutOfMemoryError e) {
                try {
                    DocumentsContract.deleteDocument(r, target);
                } catch (Exception ignored) {
                    // el proveedor no permite borrar
                }
                return "No se pudo crear la copia: " + e.getMessage() + "\nTu bóveda no ha cambiado.";
            } finally {
                Arrays.fill(password, '\0');
            }
        };
    }

    static Work.Job restore(VaultStore store, Uri source, char[] password) {
        return app -> {
            try (InputStream in = app.getContentResolver().openInputStream(source)) {
                if (in == null) throw new IOException("No se puede leer");
                Backup.Result r = Backup.read(store, in, password,
                        (d, t) -> Work.progress("Restaurando " + (d + 1) + " de " + t, d * 100 / t));
                for (VaultStore.Item item : store.load().items) {
                    if (store.thumbnail(item.id) == null) Thumbnails.create(store, item);
                }
                return "Restaurados: " + r.added + ". Ya estaban: " + r.skipped + ".";
            } catch (Exception e) {
                return "No se pudo restaurar del todo: " + e.getMessage()
                        + "\nLo que ya se había restaurado se conserva.";
            } finally {
                Arrays.fill(password, '\0');
            }
        };
    }

    /** Solo las fotos y vídeos de la galería tienen una dirección que el sistema permite borrar. */
    private static Uri mediaUri(Context c, Uri document) {
        try {
            if (!DocumentsContract.isDocumentUri(c, document)) return null;
            if (!"com.android.providers.media.documents".equals(document.getAuthority())) return null;
            String[] id = DocumentsContract.getDocumentId(document).split(":");
            long number = Long.parseLong(id[1]);
            Uri base;
            if (id[0].equals("image")) base = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
            else if (id[0].equals("video")) base = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
            else return null;
            return Uri.withAppendedPath(base, String.valueOf(number));
        } catch (Exception e) {
            return null;
        }
    }
}
