package com.akansh.sharex.server;

import android.content.Context;
import android.content.ContextWrapper;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import java.io.File;
import java.util.Arrays;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DevelopmentStorageTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder(
            ApplicationProvider.getApplicationContext().getCacheDir());

    @Test public void readsLargeDevelopmentFilesAndClearsOnlyDevelopmentData() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        Context context = new ContextWrapper(app) {
            @Override public File getDataDir() { return temporary.getRoot(); }
        };
        JsonDBHandler development = new JsonDBHandler(context);
        development.setPlugin_package("dev.sample.plugin");
        JsonDBHandler installed = new JsonDBHandler(context);
        installed.setPlugin_package("sample.plugin");
        char[] content = new char[5 * 1024 * 1024];
        Arrays.fill(content, 'a');
        String payload = "{\"resource\":\"" + new String(content) + "\"}";
        String production = "{\"saved\":true}";
        assertTrue(development.createJsonFile("project", payload));
        assertTrue(installed.createJsonFile("project", production));
        assertTrue(payload.equals(development.readJsonFile("project")));
        assertEquals(payload.length(), DevelopmentStorage.sizeBytes(context));

        DevelopmentStorage.clear(context);
        assertEquals(0L, DevelopmentStorage.sizeBytes(context));
        assertEquals("{}", development.readJsonFile("project"));
        assertEquals(production, installed.readJsonFile("project"));
    }
}
