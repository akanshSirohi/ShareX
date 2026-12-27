package com.akansh.sharex.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** File operations for a single authenticated plugin socket. */
final class PluginFiles implements Closeable {
    static final String ACTION = "plugin_file";
    static final int CHUNK_BYTES = 256 * 1024;
    private static final int MAX_TRANSFERS = 8;
    private static final int PAGE_SIZE = 128;
    private static final int MAX_HEADER_BYTES = 4096;
    private static final int MAX_BASE64_CHARS = ((CHUNK_BYTES + 2) / 3) * 4;
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(60);
    private static final Pattern ID = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final String LEGACY_PREFIX = "json:";
    private static final String STAGE_PREFIX = ".upload-";

    // Guarded by the same lock used for legacy writes and development storage clearing.
    private static final Set<Path> ACTIVE_STAGES = new HashSet<>();
    private static final Set<PluginFiles> OPEN_STORES = Collections.newSetFromMap(new WeakHashMap<>());

    private final Path directory;
    private final File legacyDirectory;
    private final LongSupplier clock;
    private final Map<String, Transfer> transfers = new HashMap<>();

    PluginFiles(File pluginDirectory) {
        this(pluginDirectory, System::currentTimeMillis);
    }

    PluginFiles(File pluginDirectory, LongSupplier clock) {
        directory = pluginDirectory.toPath().resolve("files");
        legacyDirectory = new File(pluginDirectory, "json_files");
        this.clock = clock;
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            OPEN_STORES.add(this);
        }
    }

    JSONObject handle(JSONObject request) throws JSONException {
        JSONObject response = new JSONObject().put("action", "plugin_file_result");
        String requestId = request.optString("requestId", "");
        response.put("requestId", requestId);
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            try {
                validateToken(requestId);
                reapIdleTransfers();
                Object result = switch (requiredString(request, "operation")) {
                    case "upload_begin" -> beginUpload(requestId, request.getJSONObject("data"));
                    case "upload_chunk" -> uploadChunk(request.getJSONObject("data"));
                    case "upload_commit" -> commitUpload(request.getJSONObject("data"));
                    case "read_begin" -> beginRead(requestId, request.getJSONObject("data"));
                    case "read_chunk" -> readChunk(request.getJSONObject("data"));
                    case "transfer_end" -> endTransfer(request.getJSONObject("data"));
                    case "list" -> list(request.getJSONObject("data"));
                    case "delete" -> delete(requiredString(request.getJSONObject("data"), "id"));
                    case "delete_json" -> delete(LEGACY_PREFIX + JsonDBHandler.jsonFilename(
                            requiredString(request.getJSONObject("data"), "filename")));
                    default -> throw new IllegalArgumentException("Unknown plugin file operation");
                };
                return response.put("ok", true).put("data", result);
            } catch (FileOperationException error) {
                return failure(response, error.code, error.getMessage());
            } catch (NoSuchFileException error) {
                return failure(response, "NOT_FOUND", "File not found");
            } catch (IllegalArgumentException | JSONException error) {
                return failure(response, "INVALID_ARGUMENT", error.getMessage());
            } catch (IOException | RuntimeException error) {
                return failure(response, "STORAGE_ERROR", "Unable to access plugin storage");
            }
        }
    }

    private static JSONObject failure(JSONObject response, String code, String message) throws JSONException {
        return response.put("ok", false).put("code", code).put("message", message);
    }

    private boolean beginUpload(String token, JSONObject data) throws IOException, JSONException {
        checkTransferSlot(token);
        String filename = requiredString(data, "filename");
        if (filename.trim().isEmpty() || filename.equals(".") || filename.equals("..")
                || filename.indexOf('/') >= 0 || filename.indexOf('\\') >= 0
                || filename.codePoints().anyMatch(Character::isISOControl)
                || !StandardCharsets.UTF_8.newEncoder().canEncode(filename)
                || filename.getBytes(StandardCharsets.UTF_8).length > 255) {
            throw new IllegalArgumentException("Invalid filename");
        }
        String mimeType = requiredString(data, "mimeType");
        if (!mimeType.matches("[ -~]{1,255}")) throw new IllegalArgumentException("Invalid MIME type");
        long size = requiredInteger(data, "size");
        if (size < 0) throw new IllegalArgumentException("File size must be nonnegative");
        long createdAt = clock.getAsLong();
        Long expiresAt = data.isNull("expiresAt") ? null : requiredInteger(data, "expiresAt");
        if (expiresAt != null && expiresAt <= createdAt) {
            throw new IllegalArgumentException("Expiry must be in the future");
        }

        Files.createDirectories(directory);
        sweepStages();
        String id = UUID.randomUUID().toString();
        JSONObject metadata = metadata(id, filename, size, mimeType, createdAt, expiresAt);
        byte[] header = metadata.toString().getBytes(StandardCharsets.UTF_8);
        Path stage = Files.createFile(directory.resolve(STAGE_PREFIX + id));
        RandomAccessFile output = null;
        try {
            output = new RandomAccessFile(stage.toFile(), "rw");
            output.writeInt(header.length);
            output.write(header);
            transfers.put(token, new Transfer(output, metadata, stage));
            ACTIVE_STAGES.add(stage);
            return true;
        } catch (IOException | RuntimeException error) {
            if (output != null) closeQuietly(output);
            Files.deleteIfExists(stage);
            throw error;
        }
    }

    private boolean uploadChunk(JSONObject data) throws IOException, JSONException {
        String token = transferToken(data);
        Transfer transfer = requireTransfer(token, true);
        try {
            String encoded = requiredString(data, "chunk");
            if (encoded.isEmpty() || encoded.length() > MAX_BASE64_CHARS) {
                throw new IllegalArgumentException("Invalid upload chunk size");
            }
            byte[] bytes = Base64.getDecoder().decode(encoded);
            if (bytes.length > CHUNK_BYTES || bytes.length > transfer.remaining) {
                throw new IllegalArgumentException("Upload exceeds declared file size or chunk limit");
            }
            transfer.file.write(bytes);
            transfer.remaining -= bytes.length;
            transfer.touch();
            return true;
        } catch (IOException | JSONException | IllegalArgumentException error) {
            discard(transfers.remove(token));
            throw error;
        }
    }

    private JSONObject commitUpload(JSONObject data) throws IOException, JSONException {
        String token = transferToken(data);
        Transfer transfer = requireTransfer(token, true);
        transfers.remove(token);
        try {
            if (transfer.remaining != 0) throw new IllegalArgumentException("Upload is incomplete");
            if (isExpired(transfer.metadata)) throw new FileOperationException("EXPIRED", "File expired during upload");
            transfer.file.getFD().sync();
            transfer.file.close();
            Path target = directory.resolve(transfer.metadata.getString("id"));
            Files.move(transfer.stage, target, StandardCopyOption.ATOMIC_MOVE);
            return transfer.metadata;
        } finally {
            discard(transfer);
        }
    }

    private JSONObject beginRead(String token, JSONObject data) throws IOException, JSONException {
        checkTransferSlot(token);
        String id = requiredString(data, "id");
        Path path = pathFor(id);
        BasicFileAttributes attributes = regularFile(path);
        RandomAccessFile input = new RandomAccessFile(path.toFile(), "r");
        try {
            JSONObject metadata = readMetadata(id, path, attributes, input);
            if (isExpired(metadata)) {
                input.close();
                Files.deleteIfExists(path);
                throw new FileOperationException("NOT_FOUND", "File has expired");
            }
            transfers.put(token, new Transfer(input, metadata, null));
            return metadata;
        } catch (IOException | JSONException | RuntimeException error) {
            closeQuietly(input);
            throw error;
        }
    }

    private JSONObject readChunk(JSONObject data) throws IOException, JSONException {
        String token = transferToken(data);
        Transfer transfer = requireTransfer(token, false);
        try {
            if (isExpired(transfer.metadata)) throw new FileOperationException("NOT_FOUND", "File has expired");
            byte[] buffer = new byte[(int) Math.min(CHUNK_BYTES, transfer.remaining)];
            transfer.file.readFully(buffer);
            transfer.remaining -= buffer.length;
            boolean done = transfer.remaining == 0;
            if (done) discard(transfers.remove(token));
            else transfer.touch();
            return new JSONObject().put("chunk", Base64.getEncoder().encodeToString(buffer)).put("done", done);
        } catch (IOException | JSONException error) {
            discard(transfers.remove(token));
            throw error;
        }
    }

    private JSONObject list(JSONObject data) throws IOException, JSONException {
        String after = data.isNull("cursor") ? "" : requiredString(data, "cursor");
        if (!after.isEmpty()) validateId(after);
        sweepStages();
        TreeSet<String> ids = new TreeSet<>();
        collectIds(directory, false, after, ids);
        collectIds(legacyDirectory.toPath(), true, after, ids);

        boolean hasMore = ids.size() > PAGE_SIZE;
        if (hasMore) ids.pollLast();
        JSONArray page = new JSONArray();
        for (String id : ids) {
            Path path = pathFor(id);
            BasicFileAttributes attributes = regularFile(path);
            JSONObject metadata;
            try (RandomAccessFile input = new RandomAccessFile(path.toFile(), "r")) {
                metadata = readMetadata(id, path, attributes, input);
            }
            if (isExpired(metadata)) Files.deleteIfExists(path);
            else page.put(metadata);
        }
        return new JSONObject().put("files", page)
                .put("cursor", hasMore ? ids.last() : JSONObject.NULL);
    }

    private void collectIds(Path folder, boolean legacy, String after, TreeSet<String> ids) throws IOException {
        if (Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
            for (Path entry : entries) {
                if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) continue;
                String name = entry.getFileName().toString();
                if (legacy && name.endsWith(".json.bak")) name = name.substring(0, name.length() - 4);
                String id = legacy ? LEGACY_PREFIX + name : name;
                if (!validId(id) || id.compareTo(after) <= 0) continue;
                ids.add(id);
                if (ids.size() > PAGE_SIZE + 1) ids.pollLast();
            }
        }
    }

    private boolean delete(String id) throws IOException, JSONException {
        Path path = pathFor(id);
        BasicFileAttributes attributes = regularFile(path);
        if (id.startsWith(LEGACY_PREFIX)) {
            Files.deleteIfExists(path.resolveSibling(path.getFileName() + ".new"));
        } else {
            JSONObject metadata;
            try (RandomAccessFile input = new RandomAccessFile(path.toFile(), "r")) {
                metadata = readMetadata(id, path, attributes, input);
            }
            if (isExpired(metadata)) {
                Files.delete(path);
                throw new FileOperationException("NOT_FOUND", "File has expired");
            }
        }
        Files.delete(path);
        return true;
    }

    private Path pathFor(String id) throws IOException {
        validateId(id);
        if (!id.startsWith(LEGACY_PREFIX)) return directory.resolve(id);
        Path path = legacyDirectory.toPath().resolve(id.substring(LEGACY_PREFIX.length()));
        Path backup = path.resolveSibling(path.getFileName() + ".bak");
        // Older AtomicFile versions left the last committed copy in .bak on interruption.
        if (Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS)) {
            Files.move(backup, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        return path;
    }

    private static BasicFileAttributes regularFile(Path path) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) throw new NoSuchFileException(path.toString());
        return attributes;
    }

    private static JSONObject readMetadata(String id, Path path, BasicFileAttributes attributes, RandomAccessFile input)
            throws IOException, JSONException {
        if (id.startsWith(LEGACY_PREFIX)) {
            return metadata(id, path.getFileName().toString(), attributes.size(), "application/json",
                    attributes.lastModifiedTime().toMillis(), null);
        }
        int length = input.readInt();
        if (length <= 0 || length > MAX_HEADER_BYTES) throw new IOException("Invalid file header");
        byte[] header = new byte[length];
        input.readFully(header);
        try {
            JSONObject metadata = new JSONObject(new String(header, StandardCharsets.UTF_8));
            if (!id.equals(metadata.getString("id"))
                    || attributes.size() - input.getFilePointer() != metadata.getLong("size")) {
                throw new IOException("Invalid file metadata");
            }
            return metadata;
        } catch (JSONException error) {
            throw new IOException("Invalid file metadata", error);
        }
    }

    private static JSONObject metadata(String id, String filename, long size, String mimeType, long createdAt,
                                       Long expiresAt) throws JSONException {
        return new JSONObject().put("id", id).put("filename", filename).put("size", size)
                .put("mimeType", mimeType).put("createdAt", createdAt)
                .put("expiresAt", expiresAt == null ? JSONObject.NULL : expiresAt);
    }

    private boolean isExpired(JSONObject metadata) {
        return !metadata.isNull("expiresAt") && metadata.optLong("expiresAt") <= clock.getAsLong();
    }

    private static boolean validId(String id) {
        if (ID.matcher(id).matches()) return true;
        if (!id.startsWith(LEGACY_PREFIX)) return false;
        String name = id.substring(LEGACY_PREFIX.length());
        return name.length() <= 180 && name.matches("[A-Za-z0-9_.-]*\\.json");
    }

    private static void validateId(String id) {
        if (!validId(id)) throw new IllegalArgumentException("Invalid file ID");
    }

    private static String requiredString(JSONObject data, String key) throws JSONException {
        Object value = data.get(key);
        if (!(value instanceof String)) throw new IllegalArgumentException(key + " must be a string");
        return (String) value;
    }

    private static long requiredInteger(JSONObject data, String key) throws JSONException {
        Object value = data.get(key);
        if (!(value instanceof Integer || value instanceof Long)) {
            throw new IllegalArgumentException(key + " must be an integer");
        }
        return ((Number) value).longValue();
    }

    private static void validateToken(String token) {
        if (!token.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException("Invalid request or transfer ID");
    }

    private static String transferToken(JSONObject data) throws JSONException {
        String token = requiredString(data, "transferId");
        validateToken(token);
        return token;
    }

    private void checkTransferSlot(String token) throws FileOperationException {
        if (transfers.containsKey(token)) throw new IllegalArgumentException("Transfer ID already in use");
        if (transfers.size() >= MAX_TRANSFERS) throw new FileOperationException("TRANSFER_LIMIT", "Too many open file transfers");
    }

    private Transfer requireTransfer(String token, boolean upload) throws FileOperationException {
        Transfer transfer = transfers.get(token);
        if (transfer == null || (transfer.stage != null) != upload) {
            throw new FileOperationException("TRANSFER_NOT_FOUND", "File transfer is missing or timed out");
        }
        return transfer;
    }

    private boolean endTransfer(JSONObject data) throws JSONException {
        discard(transfers.remove(transferToken(data)));
        return true;
    }

    private void sweepStages() throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, STAGE_PREFIX + "*")) {
            for (Path stage : entries) {
                if (!ACTIVE_STAGES.contains(stage) && Files.isRegularFile(stage, LinkOption.NOFOLLOW_LINKS)) {
                    Files.deleteIfExists(stage);
                }
            }
        }
    }

    void reapIdleTransfers() {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            long now = System.nanoTime();
            Iterator<Transfer> iterator = transfers.values().iterator();
            while (iterator.hasNext()) {
                Transfer transfer = iterator.next();
                if (now - transfer.lastActivity >= IDLE_NANOS) {
                    iterator.remove();
                    discard(transfer);
                }
            }
        }
    }

    @Override public void close() {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            OPEN_STORES.remove(this);
            discardTransfers();
        }
    }

    static void cancelTransfers(Path pluginDirectory) {
        synchronized (JsonDBHandler.STORAGE_LOCK) {
            Path files = pluginDirectory.resolve("files");
            for (PluginFiles store : OPEN_STORES) {
                if (files.equals(store.directory)) store.discardTransfers();
            }
        }
    }

    private void discardTransfers() {
        for (Transfer transfer : transfers.values()) discard(transfer);
        transfers.clear();
    }

    private static void discard(Transfer transfer) {
        if (transfer == null) return;
        closeQuietly(transfer.file);
        if (transfer.stage != null) {
            ACTIVE_STAGES.remove(transfer.stage);
            try { Files.deleteIfExists(transfer.stage); } catch (IOException ignored) {
                // A later sweep retries cleanup.
            }
        }
    }

    private static void closeQuietly(Closeable file) {
        try { file.close(); } catch (IOException ignored) { }
    }

    private static final class Transfer {
        final RandomAccessFile file;
        final JSONObject metadata;
        final Path stage;
        long remaining;
        long lastActivity;

        Transfer(RandomAccessFile file, JSONObject metadata, Path stage) throws JSONException {
            this.file = file;
            this.metadata = metadata;
            this.stage = stage;
            remaining = metadata.getLong("size");
            touch();
        }

        void touch() {
            lastActivity = System.nanoTime();
        }
    }

    private static final class FileOperationException extends IOException {
        final String code;

        FileOperationException(String code, String message) {
            super(message);
            this.code = code;
        }
    }
}
