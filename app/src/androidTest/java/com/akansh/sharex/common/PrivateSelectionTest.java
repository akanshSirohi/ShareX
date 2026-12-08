package com.akansh.sharex.common;

import android.content.Context;
import android.content.ContextWrapper;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PrivateSelectionTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder(
            ApplicationProvider.getApplicationContext().getCacheDir());

    @Test public void reselectsProviderFileOnceAndRemovesItsCopy() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        File files = temporary.newFolder("files");
        Context context = new ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getFilesDir() { return files; }
        };
        File original = temporary.newFile("source.txt");
        byte[] payload = "Private share payload".getBytes(StandardCharsets.UTF_8);
        Files.write(original.toPath(), payload);
        Uri uri = FileProvider.getUriForFile(app, app.getPackageName() + ".provider", original);
        PrivateSelection selection = new PrivateSelection(context);

        assertEquals(0, selection.add(Arrays.asList(uri, uri)));
        assertEquals(1, selection.paths().size());
        File copy = new File(selection.paths().get(0));
        assertNotEquals(original, copy);
        assertArrayEquals(payload, Files.readAllBytes(copy.toPath()));
        assertEquals(0, selection.add(Collections.singletonList(uri)));
        assertEquals(Collections.singletonList(copy.getAbsolutePath()), selection.paths());

        File orphan = new File(files, "shared-selection/177f53f3-65df-4468-acbd-a7dd4f8ca2d5/old.bin");
        assertTrue(orphan.getParentFile().mkdirs());
        assertTrue(orphan.createNewFile());
        selection.reclaimOrphans();
        assertFalse(orphan.getParentFile().exists());
        assertTrue(copy.isFile());

        selection.remove(copy.getAbsolutePath());
        assertFalse(copy.exists());
        assertTrue(original.isFile());
        assertTrue(selection.paths().isEmpty());
    }
}
