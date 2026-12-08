package com.akansh.sharex.server;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;

/** Shared quota for the separate dev.* namespaces on a phone. */
final class DevelopmentStorage {
    static final int MAX_FILE_BYTES = 4 * 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 32L * 1024 * 1024;
    static final int MAX_FILES = 256;

    private DevelopmentStorage() { }

    static boolean canWrite(File root, File target, int bytes) throws IOException {
        if (bytes > MAX_FILE_BYTES) return false;
        long previous = target.length();
        if (target.isFile() && bytes <= previous) return true;
        Usage usage = new Usage();
        File[] packages = root.listFiles((parent, name) -> name.startsWith("dev."));
        if (packages == null && root.exists()) throw new IOException("Cannot read development storage");
        if (packages != null) {
            for (File directory : packages) {
                if (!Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
                usage.count(directory);
                File jsonFiles = new File(directory, "json_files");
                if (Files.isDirectory(jsonFiles.toPath(), LinkOption.NOFOLLOW_LINKS)) usage.count(jsonFiles);
            }
        }
        return usage.bytes - previous + bytes <= MAX_TOTAL_BYTES
                && usage.files + (target.isFile() ? 0 : 1) <= MAX_FILES;
    }

    private static final class Usage {
        long bytes;
        int files;

        void count(File directory) throws IOException {
            File[] entries = directory.listFiles();
            if (entries == null) throw new IOException("Cannot read development storage");
            for (File file : entries) {
                if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
                if (file.getName().endsWith(".json.new") && file.delete()) continue;
                bytes += file.length();
                files++;
            }
        }
    }
}
