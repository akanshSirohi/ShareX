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

    @Test public void measuresAndClearsAllDevelopmentPackagesOnly() throws Exception {
        File root = temporary.newFolder();
        File first = new File(root, "dev.first");
        File second = new File(root, "dev.second/json_files");
        File installed = new File(root, "installed.plugin");
        assertTrue(first.mkdirs());
        assertTrue(second.mkdirs());
        assertTrue(installed.mkdirs());
        long largeFileSize = 40L * 1024 * 1024;
        writeBytes(new File(first, "project.json"), largeFileSize);
        writeBytes(new File(second, "resources.json"), 31);
        writeBytes(new File(second, "unfinished.json.new"), 7);
        File installedFile = new File(installed, "saved.json");
        writeBytes(installedFile, 101);
        File userFolder = temporary.newFolder("plugin_debug");
        File source = new File(userFolder, "index.html");
        writeBytes(source, 205);

        assertEquals(largeFileSize + 38, DevelopmentStorage.sizeBytes(root));
        DevelopmentStorage.clear(root);
        assertFalse(first.exists());
        assertFalse(second.getParentFile().exists());
        assertEquals(0L, DevelopmentStorage.sizeBytes(root));
        assertTrue(installedFile.isFile());
        assertTrue(source.isFile());
        DevelopmentStorage.clear(root);
    }

    private static void writeBytes(File file, long size) throws Exception {
        try (RandomAccessFile data = new RandomAccessFile(file, "rw")) {
            data.setLength(size);
        }
    }
}
