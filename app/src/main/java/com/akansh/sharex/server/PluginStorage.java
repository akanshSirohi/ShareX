package com.akansh.sharex.server;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;

/** ShareX-hosted data for one installed plugin. */
public final class PluginStorage {
    private PluginStorage() { }

    public static long sizeBytes(Context context, String packageName) throws IOException {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            SizeVisitor visitor = new SizeVisitor();
            visitPackage(installedPackage(JsonDBHandler.storageRoot(context), packageName), visitor);
            return visitor.bytes;
        }
    }

    public static void clear(Context context, String packageName) throws IOException {
        clear(JsonDBHandler.storageRoot(context), packageName);
    }

    static void clear(File root, String packageName) throws IOException {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            clearPackage(installedPackage(root, packageName));
        }
    }

    private static Path installedPackage(File root, String packageName) {
        if (packageName == null || packageName.startsWith("dev.")
                || !packageName.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*")) {
            throw new IllegalArgumentException("Invalid installed plugin package");
        }
        return root.toPath().resolve(packageName);
    }

    static void visitPackage(Path directory, SimpleFileVisitor<Path> visitor) throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid plugin storage directory");
        }
        Files.walkFileTree(directory, visitor);
    }

    static void clearPackage(Path directory) throws IOException {
        PluginFiles.cancelTransfers(directory);
        visitPackage(directory, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    static final class SizeVisitor extends SimpleFileVisitor<Path> {
        long bytes;

        @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            if (attributes.isRegularFile()) bytes += attributes.size();
            return FileVisitResult.CONTINUE;
        }
    }
}
