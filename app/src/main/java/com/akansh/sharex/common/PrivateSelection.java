package com.akansh.sharex.common;

import android.content.Context;
import android.content.Intent;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Owns the private share list and the fallback copies referenced by it. */
public final class PrivateSelection {
    private static final Object LOCK = new Object();
    private static final Object SHARING_LOCK = new Object();
    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor();
    public static final Executor IO = WORKER;
    private static final AtomicLong SESSION = new AtomicLong();
    static final long EXPIRY_GRACE_MILLIS = TimeUnit.MINUTES.toMillis(15);
    private static final long MAX_STAGED_BYTES = 10L * 1024 * 1024 * 1024;
    private static final long FREE_SPACE_RESERVE = 64L * 1024 * 1024;
    private static boolean sharing;
    private static ScheduledFuture<?> expiryCheck;

    private final Context context;
    private final File copies;
    private final File expiryMarkers;
    private final AtomicFile selection;

    public PrivateSelection(Context context) {
        this.context = context.getApplicationContext();
        File files = this.context.getFilesDir();
        copies = new File(files, "shared-selection");
        expiryMarkers = new File(files, "shared-selection-expiry");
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

    public static void beginSession() {
        synchronized (SHARING_LOCK) {
            sharing = true;
        }
    }

    public static void endSession(Context context) {
        synchronized (SHARING_LOCK) {
            sharing = false;
        }
        markForExpiry(context);
    }

    public static void markForExpiry(Context context) {
        SESSION.incrementAndGet();
        Context application = context.getApplicationContext();
        IO.execute(() -> new PrivateSelection(application).checkExpiry(true));
    }

    public int add(List<Uri> uris, long session) throws IOException {
        return prepare(uris, session, false, false);
    }

    /** Import copies read through the sender's URI grants. */
    public int importSharedFiles(List<Uri> uris, long session, boolean append) throws IOException {
        return prepare(uris, session, true, !append);
    }

    private int prepare(List<Uri> uris, long session, boolean externalShare, boolean replace) throws IOException {
        synchronized (LOCK) {
            if (session != currentSession()) return uris.size();
            Set<String> existing = read();
            Set<String> paths = replace ? new LinkedHashSet<>() : existing;
            pruneCopies(existing);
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
                        File file = resolve(uri, paths, remaining, session, externalShare);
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
                pruneCopies(read());
            }
            return failed;
        }
    }

    public void remove(String path) throws IOException {
        synchronized (LOCK) {
            Set<String> paths = read();
            if (paths.remove(path)) save(paths);
            pruneCopies(read());
        }
    }

    private void checkExpiry(boolean mark) {
        if (expiryCheck != null) expiryCheck.cancel(false);
        expiryCheck = null;
        long now = System.currentTimeMillis();
        try {
            long next = expire(now, mark);
            if (next != Long.MAX_VALUE) {
                expiryCheck = WORKER.schedule(() -> checkExpiry(false),
                        Math.max(1, next - now), TimeUnit.MILLISECONDS);
            }
        } catch (IOException | RuntimeException error) {
            Log.w(Constants.LOG_TAG, "Unable to expire private share copies", error);
        }
    }

    long expire(long now, boolean mark) throws IOException {
        synchronized (LOCK) {
            Set<String> paths = read();
            Set<String> expired = new LinkedHashSet<>();
            long next = Long.MAX_VALUE;
            for (String path : paths) {
                File file = new File(path);
                if (!isStaged(file)) continue;
                long deadline;
                try {
                    deadline = deadline(file.getParentFile().getName(), now, mark);
                } catch (IOException error) {
                    Log.w(Constants.LOG_TAG, "Cannot persist private share expiry", error);
                    // A full disk can prevent recording expiry. Reclaim the copy when sharing is idle.
                    deadline = now;
                }
                if (deadline <= now) expired.add(path);
                else next = Math.min(next, deadline);
            }

            synchronized (SHARING_LOCK) {
                // An active server may be streaming these files. Keep the original deadlines.
                if (sharing) {
                    pruneCopies(paths);
                    return Long.MAX_VALUE;
                }
                paths.removeAll(expired);
                pruneCopies(paths);
                if (!expired.isEmpty()) {
                    try {
                        save(paths);
                    } catch (IOException error) {
                        Log.w(Constants.LOG_TAG, "Unable to save expired private share list", error);
                    }
                    context.sendBroadcast(new Intent(Constants.BROADCAST_SERVICE_TO_ACTIVITY)
                            .setPackage(context.getPackageName())
                            .putExtra("action", Constants.ACTION_PRIVATE_SELECTION_CHANGED));
                }
            }
            return next;
        }
    }

    private long deadline(String directoryName, long now, boolean mark) throws IOException {
        File marker = new File(expiryMarkers, directoryName);
        if (marker.isFile()) {
            try {
                return Long.parseLong(new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8));
            } catch (NumberFormatException error) {
                Log.w(Constants.LOG_TAG, "Invalid private share deadline", error);
            }
        }
        if (!mark) return Long.MAX_VALUE;
        if (!expiryMarkers.isDirectory() && !expiryMarkers.mkdirs()) {
            throw new IOException("Cannot create private share expiry directory");
        }
        long deadline = now + EXPIRY_GRACE_MILLIS;
        Files.write(marker.toPath(), Long.toString(deadline).getBytes(StandardCharsets.UTF_8));
        return deadline;
    }

    private File resolve(Uri uri, Set<String> paths, long remaining, long session,
                         boolean externalShare) throws IOException {
        if (externalShare) {
            if (!"content".equals(uri.getScheme())
                    || context.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                throw new IOException("Missing read grant for shared file");
            }
            return copy(uri, remaining, session, null);
        }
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
        return copy(uri, remaining, session, directory);
    }

    private File copy(Uri uri, long remaining, long session, File directory) throws IOException {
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
        if (directory == null) {
            Files.createDirectories(copies.toPath());
            directory = Files.createTempDirectory(copies.toPath(), "incoming-").toFile();
        } else if (!directory.mkdirs()) {
            throw new IOException("Cannot create private share directory");
        }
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

    private void pruneCopies(Set<String> retained) {
        if (!Files.isDirectory(copies.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        File[] directories = copies.listFiles();
        if (directories == null) return;
        for (File directory : directories) {
            if (!Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
            File[] entries = directory.listFiles();
            if (entries == null) continue;
            for (File entry : entries) {
                if (!retained.contains(entry.getAbsolutePath())) entry.delete();
            }
            if (directory.delete()) new File(expiryMarkers, directory.getName()).delete();
        }
    }
}
