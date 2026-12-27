package com.akansh.sharex.server;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Measures and clears the phone's development plugin data. */
public final class DevelopmentStorage {
    private DevelopmentStorage() { }

    public static long sizeBytes(Context context) throws IOException {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            return sizeBytes(JsonDBHandler.storageRoot(context));
        }
    }

    public static void clear(Context context) throws IOException {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            clear(JsonDBHandler.storageRoot(context));
        }
    }

    static long sizeBytes(File root) throws IOException {
        PluginStorage.SizeVisitor visitor = new PluginStorage.SizeVisitor();
        visitDevelopmentPackages(root.toPath(), directory -> PluginStorage.visitPackage(directory, visitor));
        return visitor.bytes;
    }

    static void clear(File root) throws IOException {
        visitDevelopmentPackages(root.toPath(), PluginStorage::clearPackage);
    }

    private static void visitDevelopmentPackages(Path root, PackageAction action) throws IOException {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid plugin storage directory");
        try (DirectoryStream<Path> packages = Files.newDirectoryStream(root, "dev.*")) {
            for (Path directory : packages) {
                if (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) action.run(directory);
            }
        }
    }

    private interface PackageAction {
        void run(Path directory) throws IOException;
    }
}
