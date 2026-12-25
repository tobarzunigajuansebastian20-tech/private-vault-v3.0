package com.privatevault.app;

import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Drawable;
import android.media.MediaDataSource;
import android.media.MediaMetadataRetriever;
import com.privatevault.app.core.ChunkedCipher;
import com.privatevault.app.core.VaultStore;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Miniaturas y decodificación en memoria: nunca se escribe nada descifrado en disco. */
final class Thumbnails {
    private static final long MAX_IMAGE = 80L * 1024 * 1024;

    private Thumbnails() {}

    static final class Source extends MediaDataSource {
        private final ChunkedCipher.Reader reader;

        Source(ChunkedCipher.Reader reader) {
            this.reader = reader;
        }

        @Override
        public int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
            return size == 0 ? 0 : reader.readAt(position, buffer, offset, size);
        }

        @Override
        public long getSize() {
            return reader.size();
        }

        @Override
        public void close() throws IOException {
            reader.close();
        }
    }

    static Drawable image(VaultStore store, VaultStore.Item item, int maxSide) throws Exception {
        if (item.size > MAX_IMAGE) throw new IOException("Imagen demasiado grande para mostrarla");
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) item.size);
        store.export(item, out);
        return ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(out.toByteArray())),
                (decoder, info, source) -> {
                    int side = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    decoder.setTargetSampleSize(Math.max(1, side / maxSide));
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
    }

    /** Si falla, el archivo se muestra con un icono genérico. */
    static void create(VaultStore store, VaultStore.Item item) {
        try {
            Bitmap frame = null;
            if (item.mime.startsWith("image/")) {
                Drawable d = image(store, item, 320);
                frame = Bitmap.createBitmap(d.getIntrinsicWidth(), d.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, frame.getWidth(), frame.getHeight());
                d.draw(new android.graphics.Canvas(frame));
            } else if (item.mime.startsWith("video/")) {
                try (Source s = new Source(store.open(item.id));
                     MediaMetadataRetriever r = new MediaMetadataRetriever()) {
                    r.setDataSource(s);
                    frame = r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320);
                }
            }
            if (frame == null) return;
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            frame.compress(Bitmap.CompressFormat.JPEG, 80, jpeg);
            store.setThumbnail(item.id, jpeg.toByteArray());
        } catch (Exception | OutOfMemoryError ignored) {
            // la miniatura es opcional
        }
    }
}
