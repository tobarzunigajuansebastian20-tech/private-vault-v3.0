package com.privatevault.app.core;

import java.io.*;
import java.nio.file.*;

/** Escrituras atómicas: un cierre inesperado deja la versión anterior o la nueva, nunca media. */
public final class SafeFiles {
    private SafeFiles() {}

    public static void write(File target, byte[] data) throws IOException {
        File tmp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
            out.getFD().sync();
        }
        move(tmp, target);
    }

    public static void move(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    public static byte[] read(File f) throws IOException {
        return Files.readAllBytes(f.toPath());
    }
}
