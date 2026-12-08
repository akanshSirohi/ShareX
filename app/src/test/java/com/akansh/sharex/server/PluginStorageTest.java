package com.akansh.sharex.server;

import java.io.File;
import java.io.RandomAccessFile;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PluginStorageTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void pluginStorageRejectsCrossNamespacePaths() {
        File directory = new File("plugins/dev.sample/json_files");
        assertEquals(new File(directory, "notes.json"), JsonDBHandler.safeFile(directory, "notes.json"));
        for (String name : new String[]{"../other.json", "/other.json", "C:\\other.json", "..", "folder/name.json"}) {
            assertThrows(IllegalArgumentException.class, () -> JsonDBHandler.safeFile(directory, name));
        }
    }

    @Test public void developmentQuotaIsSharedAndAllowsDataToShrink() throws Exception {
        File root = temporary.newFolder();
        File first = new File(root, "dev.first");
        File second = new File(root, "dev.second/json_files");
        File installed = new File(root, "installed.plugin");
        assertTrue(first.mkdirs());
        assertTrue(second.mkdirs());
        assertTrue(installed.mkdirs());
        File installedFile = new File(installed, "saved.json");
        try (RandomAccessFile data = new RandomAccessFile(installedFile, "rw")) {
            data.setLength(DevelopmentStorage.MAX_TOTAL_BYTES);
        }
        File target = new File(second, "readme.json");
        assertTrue(DevelopmentStorage.canWrite(root, target, DevelopmentStorage.MAX_FILE_BYTES));
        assertFalse(DevelopmentStorage.canWrite(root, target, DevelopmentStorage.MAX_FILE_BYTES + 1));

        File previous = new File(first, "legacy.json");
        try (RandomAccessFile data = new RandomAccessFile(previous, "rw")) {
            data.setLength(DevelopmentStorage.MAX_TOTAL_BYTES);
        }
        assertFalse(DevelopmentStorage.canWrite(root, target, 1));
        assertTrue(DevelopmentStorage.canWrite(root, previous, 1));
        assertTrue(installedFile.isFile());
    }

    @Test public void abandonedAtomicWritesDoNotConsumeFileSlots() throws Exception {
        File root = temporary.newFolder();
        File directory = new File(root, "dev.project");
        assertTrue(directory.mkdir());
        File abandoned = new File(directory, "abandoned.json.new");
        assertTrue(abandoned.createNewFile());
        for (int i = 0; i < DevelopmentStorage.MAX_FILES; i++) {
            assertTrue(new File(directory, i + ".json").createNewFile());
        }
        File target = new File(directory, "extra.json");
        assertFalse(DevelopmentStorage.canWrite(root, target, 1));
        assertFalse(abandoned.exists());
        assertTrue(new File(directory, "0.json").delete());
        assertTrue(DevelopmentStorage.canWrite(root, target, 1));
    }
}
