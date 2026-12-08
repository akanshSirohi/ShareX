package com.akansh.sharex.common;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.AtomicFile;
import android.util.Log;

import com.akansh.sharex.server.UriResolverUtil;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Owns the private share list and the fallback copies referenced by it. */
public final class PrivateSelection {
    private static final Object LOCK = new Object();
    public static final Executor IO = Executors.newSingleThreadExecutor();
    private static final AtomicLong SESSION = new AtomicLong();
    private static final long MAX_STAGED_BYTES = 10L * 1024 * 1024 * 1024;
    private static final long FREE_SPACE_RESERVE = 64L * 1024 * 1024;

    private final Context context;
    private final File copies;
    private final AtomicFile selection;

    public PrivateSelection(Context context) {
        this.context = context.getApplicationContext();
        File files = this.context.getFilesDir();
        copies = new File(files, "shared-selection");
        selection = new AtomicFile(new File(files.getParentFile(), "pFilesList.bin"));
    }

    public List<String> paths() throws IOException {
        synchronized (LOCK) {
            return new ArrayList<>(read());
        }
    }

    public static long currentSession() {
        return SESSION.get();
    }

    public static void endSession(Context context) {
        SESSION.incrementAndGet();
        Context application = context.getApplicationContext();
        IO.execute(() -> new PrivateSelection(application).discardStagedCopies());
    }

    public int add(List<Uri> uris, long session) throws IOException {
        synchronized (LOCK) {
            if (session != currentSession()) return uris.size();
            Set<String> paths = read();
            prune(copies, paths);
            int failed = 0;
            try {
                long remaining = MAX_STAGED_BYTES;
                boolean changed = false;
                for (String path : paths) {
                    File file = new File(path);
                    if (isStaged(file)) remaining -= file.length();
                }
                for (Uri uri : uris) {
                    if (session != currentSession()) return uris.size();
                    try {
                        File file = resolve(uri, paths, remaining, session);
                        if (paths.add(file.getAbsolutePath())) {
                            changed = true;
                            if (isStaged(file)) remaining -= file.length();
                        }
                    } catch (IOException | RuntimeException error) {
                        Log.w(Constants.LOG_TAG, "Unable to prepare selected file", error);
                        failed++;
                    }
                }
                if (session != currentSession()) return uris.size();
                if (changed) save(paths);
            } finally {
                prune(copies, read());
            }
            return failed;
        }
    }

    public void remove(String path) throws IOException {
        synchronized (LOCK) {
            Set<String> paths = read();
            if (paths.remove(path)) save(paths);
            prune(copies, read());
        }
    }

    public void discardStagedCopies() {
        synchronized (LOCK) {
            // These snapshots belong to the ended session. Free space even if the list cannot be rewritten.
            Set<String> paths;
            try {
                paths = read();
            } catch (IOException | RuntimeException error) {
                Log.w(Constants.LOG_TAG, "Unable to read private share list during cleanup", error);
                return;
            } finally {
                prune(copies, Collections.emptySet());
            }
            try {
                if (paths.removeIf(path -> isStaged(new File(path)))) save(paths);
            } catch (IOException | RuntimeException error) {
                Log.w(Constants.LOG_TAG, "Unable to update private share list after cleanup", error);
            }
        }
    }

    private File resolve(Uri uri, Set<String> paths, long remaining, long session) throws IOException {
        String resolved = null;
        try {
            resolved = UriResolverUtil.getPath(context, uri);
        } catch (RuntimeException ignored) { }
        if (resolved != null) {
            File file = new File(resolved);
            if (file.isFile() && file.canRead() && resolved.indexOf('\n') < 0
                    && resolved.indexOf('\r') < 0) return file;
        }

        File directory = new File(copies, uriKey(uri));
        for (String path : paths) {
            File file = new File(path);
            if (directory.equals(file.getParentFile())) return file;
        }

        String name = "Shared file";
        long size = -1;
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameColumn >= 0 && !cursor.isNull(nameColumn)) name = cursor.getString(nameColumn);
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn);
            }
        } catch (RuntimeException ignored) { } // Some providers only implement openInputStream.
        name = name.replaceAll("[/\\\\\\r\\n]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "Shared file";
        if (remaining < 0 || size > remaining) throw new IOException("Private share storage limit reached");
        if (!directory.mkdirs()) throw new IOException("Cannot create private share directory");
        File file = new File(directory, name);
        try {
            long available = Math.min(remaining, directory.getUsableSpace() - FREE_SPACE_RESERVE);
            if (available < 0 || size > available) throw new IOException("Insufficient storage for private share");
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(file)) {
                if (input == null) throw new IOException("Unreadable file");
                byte[] buffer = new byte[64 * 1024];
                long copied = 0;
                long nextSpaceCheck = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (session != currentSession()) throw new IOException("Sharing session ended");
                    if (copied + count > available) throw new IOException("Private share storage limit reached");
                    if (copied >= nextSpaceCheck) {
                        if (directory.getUsableSpace() < FREE_SPACE_RESERVE + 1024 * 1024) {
                            throw new IOException("Insufficient storage for private share");
                        }
                        nextSpaceCheck = copied + 1024 * 1024;
                    }
                    output.write(buffer, 0, count);
                    copied += count;
                }
            }
            return file;
        } catch (IOException | RuntimeException error) {
            file.delete();
            directory.delete();
            throw error;
        }
    }

    private static String uriKey(Uri uri) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(uri.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder(digest.length * 2);
            for (byte value : digest) key.append(String.format(Locale.ROOT, "%02x", value & 255));
            return key.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private boolean isStaged(File file) {
        File directory = file.getParentFile();
        return directory != null && copies.equals(directory.getParentFile());
    }

    private Set<String> read() throws IOException {
        Set<String> paths = new LinkedHashSet<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(selection.openRead(), StandardCharsets.UTF_8))) {
            String path;
            while ((path = reader.readLine()) != null) {
                File file = new File(path);
                if (file.isFile() && file.canRead()) paths.add(path);
            }
        } catch (FileNotFoundException error) {
            if (selection.getBaseFile().exists()) throw error;
        }
        return paths;
    }

    private void save(Set<String> paths) throws IOException {
        FileOutputStream output = selection.startWrite();
        try {
            output.write(String.join("\n", paths).getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
            selection.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            selection.failWrite(output);
            throw error;
        }
        if (!read().equals(paths)) throw new IOException("Cannot save private share list");
    }

    static void prune(File root, Set<String> retained) {
        if (!Files.isDirectory(root.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        File[] directories = root.listFiles();
        if (directories == null) return;
        for (File directory : directories) {
            if (!Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
            File[] entries = directory.listFiles();
            if (entries == null) continue;
            for (File entry : entries) {
                if (!retained.contains(entry.getAbsolutePath())) entry.delete();
            }
            directory.delete(); // Only succeeds when no referenced copy remains.
        }
    }
}
