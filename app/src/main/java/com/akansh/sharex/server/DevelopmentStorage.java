package com.akansh.sharex.server;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;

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
        SizeVisitor visitor = new SizeVisitor();
        visitDevelopmentPackages(root.toPath(), visitor);
        return visitor.bytes;
    }

    static void clear(File root) throws IOException {
        visitDevelopmentPackages(root.toPath(), new SimpleFileVisitor<Path>() {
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

    private static void visitDevelopmentPackages(Path root, SimpleFileVisitor<Path> visitor) throws IOException {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid plugin storage directory");
        try (DirectoryStream<Path> packages = Files.newDirectoryStream(root, "dev.*")) {
            for (Path directory : packages) {
                if (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                    Files.walkFileTree(directory, visitor);
                }
            }
        }
    }

    private static final class SizeVisitor extends SimpleFileVisitor<Path> {
        private long bytes;

        @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            if (attributes.isRegularFile()) bytes += attributes.size();
            return FileVisitResult.CONTINUE;
        }
    }
}
