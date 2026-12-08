package com.akansh.sharex.server;

import android.content.Context;
import android.content.SharedPreferences;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import com.akansh.sharex.common.Constants;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class UploadStorage {
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024 * 1024;
    // Allow multipart framing in addition to the file payload limit.
    static final long MAX_REQUEST_BYTES = MAX_FILE_BYTES + 1024 * 1024;
    static final long SPACE_CHECK_INTERVAL = 1024 * 1024;
    private static final long FREE_SPACE_RESERVE = 64L * 1024 * 1024;
    private static final String CACHE_NAME = "http-upload";
    private static final String PART_PREFIX = ".sharex-upload-";
    private static final Set<File> cleanedCaches = new HashSet<>();
    private static boolean recoveredPartials;
    private static long stagedBytes;

    private final Context context;
    private final SharedPreferences partials;

    UploadStorage(Context context) {
        this.context = context;
        partials = context.getSharedPreferences("upload_partials", Context.MODE_PRIVATE);
    }

    File stagingDirectory(File destination) throws IOException {
        File internalCache = prepareCache(context.getCacheDir());
        if (sameDevice(internalCache, destination)) return internalCache;
        for (File cache : context.getExternalCacheDirs()) {
            if (cache != null && sameDevice(cache, destination)) {
                try {
                    return prepareCache(cache);
                } catch (IOException error) {
                    Log.w(Constants.LOG_TAG, "Unable to use upload cache on destination volume", error);
                }
            }
        }
        return internalCache;
    }

    private File prepareCache(File parent) throws IOException {
        File directory = new File(parent.getCanonicalFile(), CACHE_NAME);
        synchronized (UploadStorage.class) {
            if (Files.isSymbolicLink(directory.toPath())) throw new IOException("Invalid upload cache");
            if (!recoveredPartials) {
                recoverPartials();
                recoveredPartials = true;
            }
            if (!cleanedCaches.contains(directory)) {
                File[] files = directory.listFiles();
                if (files != null) {
                    for (File file : files) {
                        if (!Files.isDirectory(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                            Files.deleteIfExists(file.toPath());
                        }
                    }
                }
                if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create upload cache");
                cleanedCaches.add(directory);
            }
        }
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Cannot prepare upload cache");
        }
        return directory;
    }

    public static void reclaimAbandoned(Context context) {
        UploadStorage storage = new UploadStorage(context);
        try {
            storage.prepareCache(context.getCacheDir());
        } catch (IOException | RuntimeException error) {
            Log.w(Constants.LOG_TAG, "Unable to clean abandoned uploads", error);
        }
        for (File cache : context.getExternalCacheDirs()) {
            if (cache == null) continue;
            try {
                storage.prepareCache(cache);
            } catch (IOException | RuntimeException error) {
                Log.w(Constants.LOG_TAG, "Unable to clean abandoned uploads on external storage", error);
            }
        }
    }

    static boolean sameDevice(File first, File second) {
        try {
            return Os.stat(first.getPath()).st_dev == Os.stat(second.getPath()).st_dev;
        } catch (ErrnoException error) {
            return false;
        }
    }

    static void requireSpace(File directory, long bytes) throws Rejected {
        long available = directory.getUsableSpace() - FREE_SPACE_RESERVE;
        if (bytes > available) throw new Rejected(507, "Insufficient storage for upload");
    }

    static synchronized void reserve(long bytes) throws Rejected {
        if (bytes > MAX_REQUEST_BYTES - stagedBytes) {
            throw new Rejected(503, "Upload storage is busy. Try again after other uploads finish.");
        }
        stagedBytes += bytes;
    }

    static synchronized void release(long bytes) {
        stagedBytes -= bytes;
    }

    void publish(File source, File destination) throws IOException {
        try {
            Os.rename(source.getPath(), destination.getPath());
            return;
        } catch (ErrnoException error) {
            if (error.errno != OsConstants.EXDEV && error.errno != OsConstants.EACCES
                    && error.errno != OsConstants.EPERM) {
                throw new IOException("Cannot store uploaded file", error);
            }
        }

        // A volume with no app cache needs a copy. Record the partial before creating it.
        File directory = destination.getParentFile().getCanonicalFile();
        requireSpace(directory, source.length());
        String name = PART_PREFIX + UUID.randomUUID() + ".part";
        File partial = new File(directory, name);
        if (!partials.edit().putString(name, partial.getAbsolutePath()).commit()) {
            throw new IOException("Cannot record upload temporary file");
        }
        try {
            Files.copy(source.toPath(), partial.toPath());
            Os.rename(partial.getPath(), destination.getPath());
        } catch (ErrnoException error) {
            throw new IOException("Cannot store uploaded file", error);
        } finally {
            clearPartial(name, partial);
        }
    }

    private void recoverPartials() {
        for (Map.Entry<String, ?> entry : partials.getAll().entrySet()) {
            if (!(entry.getValue() instanceof String)) continue;
            String name = entry.getKey();
            File file = new File((String) entry.getValue());
            if (name.matches("\\.sharex-upload-[0-9a-f-]{36}\\.part") && name.equals(file.getName())) {
                try {
                    File parent = file.getParentFile();
                    if (parent != null && parent.isDirectory() && parent.equals(parent.getCanonicalFile())) {
                        clearPartial(name, file);
                    }
                } catch (IOException | RuntimeException error) {
                    Log.w(Constants.LOG_TAG, "Unable to locate abandoned upload", error);
                }
            }
        }
    }

    private void clearPartial(String name, File partial) {
        try {
            Files.deleteIfExists(partial.toPath());
            partials.edit().remove(name).apply();
        } catch (IOException | RuntimeException error) {
            Log.w(Constants.LOG_TAG, "Unable to clean upload partial", error);
        }
    }

    static final class Rejected extends IOException {
        final int status;

        Rejected(int status, String message) {
            super(message);
            this.status = status;
            }
    }
}
