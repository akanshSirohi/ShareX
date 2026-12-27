package com.akansh.sharex.server;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.*;

public class PluginFilesTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    private int nextRequest;
    private final AtomicLong now = new AtomicLong(1000);

    @Test public void roundTripsBinaryAcrossFramesAndDeletesFromDisk() throws Exception {
        File root = temporary.newFolder();
        byte[] bytes = new byte[10 * 1024 * 1024 + 37];
        new Random(7).nextBytes(bytes);
        String name = "Photo café 📷.zip";
        JSONObject metadata;
        try (PluginFiles firstSocket = new PluginFiles(root, now::get)) {
            metadata = upload(firstSocket, name, bytes, null);
        }
        String id = metadata.getString("id");
        try (PluginFiles nextSocket = new PluginFiles(root, now::get)) {
            JSONObject opened = ok(nextSocket, "read_begin", id(id), "download");
            assertEquals(name, opened.getString("filename"));
            assertEquals("application/zip", opened.getString("mimeType"));
            assertEquals(bytes.length, opened.getLong("size"));
            assertEquals(now.get(), opened.getLong("createdAt"));
            assertTrue(opened.isNull("expiresAt"));
            assertArrayEquals(bytes, download(nextSocket, "download"));
            assertTrue((Boolean) okValue(nextSocket, "delete", id(id), unique()));
            assertFalse(new File(root, "files/" + id).exists());
            assertError("NOT_FOUND", nextSocket, "read_begin", id(id));
            assertError("NOT_FOUND", nextSocket, "delete", id(id));
        }
    }

    @Test public void listsPersistentTemporaryAndLegacyFilesAndCleansExpiredBytes() throws Exception {
        File root = temporary.newFolder();
        File legacy = new File(root, "json_files");
        assertTrue(legacy.mkdir());
        Files.write(new File(root, "internal.json").toPath(), new byte[1]);
        Files.write(new File(legacy, "partial.json.new").toPath(), new byte[1]);
        byte[] json = "{\"works\":true}".getBytes(StandardCharsets.UTF_8);
        Files.write(new File(legacy, "sample.json").toPath(), json);
        Files.write(new File(legacy, "backup.json.bak").toPath(), json);

        try (PluginFiles files = new PluginFiles(root, now::get)) {
            JSONObject persistent = upload(files, "empty.txt", new byte[0], null);
            JSONObject expiring = upload(files, "temp.pdf", new byte[]{ 4 }, 1100L);
            JSONObject expiresDuringRead = upload(files, "temp2.pdf", new byte[]{ 7 }, 1100L);
            String expiredId = expiring.getString("id");
            String persistentId = persistent.getString("id");
            JSONObject listing = ok(files, "list", new JSONObject(), unique());
            assertEquals(Set.of(persistentId, expiredId, expiresDuringRead.getString("id"),
                            "json:sample.json", "json:backup.json"), ids(listing));
            assertEquals(1100L, expiring.getLong("expiresAt"));
            assertTrue(persistent.isNull("expiresAt"));
            assertTrue(new File(legacy, "backup.json").isFile());

            JSONObject old = ok(files, "read_begin", id("json:sample.json"), "legacy-read");
            assertEquals("application/json", old.getString("mimeType"));
            assertEquals("sample.json", old.getString("filename"));
            assertArrayEquals(json, download(files, "legacy-read"));
            okValue(files, "delete_json", new JSONObject().put("filename", "sample"), unique());
            assertFalse(new File(legacy, "sample.json").exists());
            assertError("NOT_FOUND", files, "read_begin", id("json:sample.json"));
            okValue(files, "delete", id("json:backup.json"), unique());
            assertFalse(new File(legacy, "backup.json").exists());

            ok(files, "read_begin", id(expiresDuringRead.getString("id")), "old-read");
            now.set(1100L);
            assertError("NOT_FOUND", files, "read_chunk", transfer("old-read"));
            assertError("NOT_FOUND", files, "read_begin", id(expiredId));
            assertEquals(Set.of(persistentId), ids(ok(files, "list", new JSONObject(), unique())));
            assertFalse(new File(root, "files/" + expiredId).exists());
            assertFalse(new File(root, "files/" + expiresDuringRead.getString("id")).exists());
            ok(files, "read_begin", id(persistentId), "empty-read");
            assertArrayEquals(new byte[0], download(files, "empty-read"));
        }
    }

    @Test public void scopesIdsAndTransfersAndCleansUpInterruptedWrites() throws Exception {
        File installed = temporary.newFolder("sample.plugin");
        File development = temporary.newFolder("dev.sample.plugin");
        File otherPlugin = temporary.newFolder("other.plugin");
        File stages = new File(installed, "files");
        assertTrue(stages.mkdir());
        Files.write(new File(stages, ".upload-from-prior-process").toPath(), new byte[] { 42 });
        try (PluginFiles first = new PluginFiles(installed, now::get);
             PluginFiles peer = new PluginFiles(installed, now::get);
             PluginFiles dev = new PluginFiles(development, now::get);
             PluginFiles other = new PluginFiles(otherPlugin, now::get)) {
            JSONObject saved = upload(first, "same.bin", new byte[]{ 0, -1 }, null);
            String id = saved.getString("id");
            assertEquals(1, stages.list().length);
            for (PluginFiles separate : new PluginFiles[]{dev, other}) {
                assertError("NOT_FOUND", separate, "read_begin", id(id));
                assertError("NOT_FOUND", separate, "delete", id(id));
                assertTrue(ids(ok(separate, "list", new JSONObject(), unique())).isEmpty());
            }

            okValue(first, "upload_begin", uploadData("partial.zip", 3, null), "partial");
            chunk(first, "partial", new byte[]{ 1 });
            assertEquals(Set.of(id), ids(ok(peer, "list", new JSONObject(), unique())));
            assertEquals(2, stages.list().length);
            assertError("TRANSFER_NOT_FOUND", peer, "upload_commit", transfer("partial"));
            assertError("INVALID_ARGUMENT", first, "upload_commit", transfer("partial"));
            assertEquals(1, stages.list().length);

            okValue(first, "upload_begin", uploadData("interrupted.zip", 3, null), "interrupted");
            chunk(first, "interrupted", new byte[]{ 1 });
            first.close();
            assertEquals(1, stages.list().length);
            assertEquals(Set.of(id), ids(ok(peer, "list", new JSONObject(), unique())));
            assertError("TRANSFER_NOT_FOUND", peer, "upload_commit", transfer("interrupted"));
            assertError("INVALID_ARGUMENT", peer, "read_begin", id("json:../internal.json"));
            assertError("INVALID_ARGUMENT", peer, "delete_json", new JSONObject().put("filename", "../internal"));
            assertError("INVALID_ARGUMENT", peer, "upload_begin", uploadData("../escape.zip", 0, null));
            assertError("INVALID_ARGUMENT", peer, "upload_begin",
                    uploadData("negative.zip", -1, null));
        }
    }

    @Test public void clearingInstalledStorageCancelsOnlyItsTransfers() throws Exception {
        File root = temporary.newFolder();
        File installed = new File(root, "sample.plugin");
        File development = new File(root, "dev.sample.plugin");
        try (PluginFiles files = new PluginFiles(installed, now::get);
             PluginFiles peer = new PluginFiles(installed, now::get);
             PluginFiles dev = new PluginFiles(development, now::get)) {
            String id = upload(files, "saved.txt", new byte[]{1}, null).getString("id");
            Files.write(new File(installed, "notes.json").toPath(), new byte[]{2});
            ok(peer, "read_begin", id(id), "download");
            okValue(files, "upload_begin", uploadData("partial.txt", 1, null), "upload");
            okValue(dev, "upload_begin", uploadData("development.txt", 1, null), "development");
            chunk(dev, "development", new byte[]{3});

            PluginStorage.clear(root, "sample.plugin");

            assertFalse(installed.exists());
            assertError("TRANSFER_NOT_FOUND", files, "upload_commit", transfer("upload"));
            assertError("TRANSFER_NOT_FOUND", peer, "read_chunk", transfer("download"));
            assertThrows(IllegalArgumentException.class, () -> PluginStorage.clear(root, "dev.sample.plugin"));
            assertEquals("development.txt", ok(dev, "upload_commit", transfer("development"), unique())
                    .getString("filename"));
            assertEquals("fresh.txt", upload(files, "fresh.txt", new byte[]{4}, null).getString("filename"));
        }
    }

    @Test public void transfersFilesAbove64MiB() throws Exception {
        byte[] buffer = new byte[PluginFiles.CHUNK_BYTES];
        Arrays.fill(buffer, (byte) 42);
        int chunks = 257;
        long size = (long) chunks * buffer.length;
        try (PluginFiles files = new PluginFiles(temporary.newFolder(), now::get)) {
            okValue(files, "upload_begin", uploadData("model.onnx", size, null), "upload");
            for (int index = 0; index < chunks; index++) chunk(files, "upload", buffer);
            JSONObject uploaded = ok(files, "upload_commit", transfer("upload"), unique());
            JSONObject opened = ok(files, "read_begin", id(uploaded.getString("id")), "download");
            assertEquals(size, opened.getLong("size"));
            String expected = Base64.getEncoder().encodeToString(buffer);
            for (int index = 0; index < chunks; index++) {
                JSONObject downloaded = ok(files, "read_chunk", transfer("download"), unique());
                assertEquals(expected, downloaded.getString("chunk"));
                assertEquals(index == chunks - 1, downloaded.getBoolean("done"));
            }
        }
    }

    @Test public void listsMetadataAcrossPages() throws Exception {
        File root = temporary.newFolder();
        File legacy = new File(root, "json_files");
        assertTrue(legacy.mkdir());
        Set<String> expected = new HashSet<>();
        for (int i = 0; i < 130; i++) {
            String name = "file-" + i + ".json";
            Files.write(new File(legacy, name).toPath(), new byte[0]);
            expected.add("json:" + name);
        }
        try (PluginFiles files = new PluginFiles(root, now::get)) {
            JSONObject first = ok(files, "list", new JSONObject(), unique());
            assertEquals(128, ids(first).size());
            JSONObject second = ok(files, "list", new JSONObject().put("cursor", first.getString("cursor")), unique());
            assertEquals(2, ids(second).size());
            assertTrue(second.isNull("cursor"));
            Set<String> all = ids(first);
            all.addAll(ids(second));
            assertEquals(expected, all);
        }
    }

    private JSONObject upload(PluginFiles files, String name, byte[] bytes, Long expiresAt) throws Exception {
        String token = unique();
        okValue(files, "upload_begin", uploadData(name, bytes.length, expiresAt), token);
        for (int offset = 0; offset < bytes.length; offset += PluginFiles.CHUNK_BYTES) {
            chunk(files, token, Arrays.copyOfRange(bytes, offset, Math.min(bytes.length, offset + PluginFiles.CHUNK_BYTES)));
        }
        return ok(files, "upload_commit", transfer(token), unique());
    }

    private byte[] download(PluginFiles files, String token) throws Exception {
        ByteArrayOutputStream contents = new ByteArrayOutputStream();
        JSONObject response;
        do {
            response = ok(files, "read_chunk", transfer(token), unique());
            contents.write(Base64.getDecoder().decode(response.getString("chunk")));
        } while (!response.getBoolean("done"));
        return contents.toByteArray();
    }

    private void chunk(PluginFiles files, String token, byte[] bytes) throws Exception {
        okValue(files, "upload_chunk", transfer(token).put("chunk", Base64.getEncoder().encodeToString(bytes)), unique());
    }

    private Object okValue(PluginFiles files, String operation, JSONObject data, String requestId) throws Exception {
        JSONObject response = request(files, operation, data, requestId);
        assertTrue(response.toString(), response.getBoolean("ok"));
        return response.get("data");
    }

    private JSONObject ok(PluginFiles files, String operation, JSONObject data, String requestId) throws Exception {
        return (JSONObject) okValue(files, operation, data, requestId);
    }

    private void assertError(String code, PluginFiles files, String operation, JSONObject data) throws Exception {
        JSONObject response = request(files, operation, data, unique());
        assertFalse(response.toString(), response.getBoolean("ok"));
        assertEquals(code, response.getString("code"));
    }

    private JSONObject request(PluginFiles files, String operation, JSONObject data, String requestId) throws Exception {
        JSONObject response = files.handle(new JSONObject().put("operation", operation).put("data", data)
                .put("requestId", requestId));
        assertEquals("plugin_file_result", response.getString("action"));
        assertEquals(requestId, response.getString("requestId"));
        return response;
    }

    private String unique() { return "request-" + (++nextRequest); }

    private static JSONObject id(String id) throws Exception { return new JSONObject().put("id", id); }

    private static JSONObject transfer(String token) throws Exception { return new JSONObject().put("transferId", token); }

    private static JSONObject uploadData(String filename, long size, Long expiresAt) throws Exception {
        return new JSONObject().put("filename", filename).put("size", size).put("mimeType", "application/zip")
                .put("expiresAt", expiresAt == null ? JSONObject.NULL : expiresAt);
    }

    private static Set<String> ids(JSONObject listing) throws Exception {
        Set<String> ids = new HashSet<>();
        JSONArray files = listing.getJSONArray("files");
        for (int i = 0; i < files.length(); i++) ids.add(files.getJSONObject(i).getString("id"));
        return ids;
    }
}
