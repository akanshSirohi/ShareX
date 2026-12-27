package com.akansh.plugins.ui;

import android.os.Looper;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.akansh.sharex.R;
import com.akansh.sharex.common.Constants;
import com.akansh.sharex.common.Utils;
import com.akansh.plugins.PluginsManager;
import com.akansh.plugins.StorePluginsAdapter;
import com.akansh.plugins.InstalledPluginsAdapter;
import com.akansh.plugins.common.Plugin;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.ArrayList;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.allOf;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PluginCatalogTest {
    @Test
    public void pluginCardsUseParentThemeAndStoreTabRendersAfterRecreation() throws Exception {
        AtomicReference<File> catalogFile = new AtomicReference<>();
        AtomicReference<byte[]> previousCatalog = new AtomicReference<>();
        try (ActivityScenario<PluginsActivity> scenario = ActivityScenario.launch(PluginsActivity.class)) {
            scenario.onActivity(activity -> {
                File catalog = new File(activity.getPluginsManager().getPlugins_dir(), Constants.APPS_CONFIG);
                catalogFile.set(catalog);
                try {
                    previousCatalog.set(catalog.exists() ? Files.readAllBytes(catalog.toPath()) : null);
                    Files.write(catalog.toPath(), CATALOG.getBytes(StandardCharsets.UTF_8));
                } catch (Exception e) { throw new AssertionError(e); }
                // Reproduce the original crash: adapters receive an application context.
                // Their cards must still inflate with the themed RecyclerView's context.
                RecyclerView parent = new RecyclerView(activity);
                parent.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(activity));
                ArrayList<Plugin> plugins = new ArrayList<>();
                plugins.add(new Plugin("test", "Test Plugin", "sharex.test.plugin", "Test", "Test", "1.0", 1));
                StorePluginsAdapter store = new StorePluginsAdapter(activity.getApplicationContext(), plugins);
                StorePluginsAdapter.ItemViewHolder holder = store.onCreateViewHolder(parent, 0);
                store.onBindViewHolder(holder, 0);
                assertTrue(holder.itemView.isClickable());
                assertFalse(holder.plugin_description.isClickable());
                plugins.get(0).setPlugin_installed(true);
                store.onBindViewHolder(holder, 0);
                assertTrue(holder.itemView.isEnabled());
                InstalledPluginsAdapter installed = new InstalledPluginsAdapter(activity.getApplicationContext(), plugins);
                installed.onBindViewHolder(installed.onCreateViewHolder(parent, 0), 0);
            });
            onView(allOf(withText("Store"), isDisplayed())).perform(click());
            onView(withId(R.id.storePluginsList)).check((view, error) -> {
                if (error != null) throw error;
                assertTrue("Store cards should be laid out", ((RecyclerView) view).getChildCount() > 0);
            });
            scenario.recreate();
            onView(withId(R.id.storePluginsList)).check((view, error) -> {
                if (error != null) throw error;
                assertTrue(((RecyclerView) view).getChildCount() > 0);
            });
        } finally {
            if (catalogFile.get() != null) restore(catalogFile.get(), previousCatalog.get());
        }
    }

    @Test
    public void installedCardPermissionAndStorageControls() throws Exception {
        android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        String packageName = "sharex.card.instrumentation";
        String uid = java.util.UUID.randomUUID().toString();
        File data = new File(context.getDataDir(), "plugins/plugin_files/" + packageName + "/notes.json");
        assertTrue(data.getParentFile().isDirectory() || data.getParentFile().mkdirs());
        Files.write(data.toPath(), "test data".getBytes(StandardCharsets.UTF_8));
        try (com.akansh.plugins.PluginsDBHelper db = new com.akansh.plugins.PluginsDBHelper(context)) {
            try {
                assertTrue(db.insertPlugin(new Plugin(uid, "Card Test Plugin", packageName, "Sample plugin",
                        "ShareX", "1.0", 1)));
                try (ActivityScenario<PluginsActivity> scenario = ActivityScenario.launch(PluginsActivity.class)) {
                    onView(withId(R.id.plugins_more)).perform(click());
                    onView(withText(R.string.plugin_zip_install)).check(
                            androidx.test.espresso.assertion.ViewAssertions.matches(isDisplayed()));
                    androidx.test.espresso.Espresso.pressBack();

                    var cardMenu = allOf(withId(R.id.plugin_more), hasSibling(withText("Card Test Plugin")));
                    onView(cardMenu).perform(click());
                    onView(withText(R.string.plugin_require_permission)).perform(click());
                    onView(withText(R.string.plugin_permission_disable_action)).perform(click());
                    scenario.recreate();
                    onView(cardMenu).perform(click());
                    assertFalse(db.getInstalledPlugins().stream()
                            .filter(plugin -> uid.equals(plugin.getPlugin_uid())).findFirst().orElseThrow()
                            .isPermissionRequired());
                    onView(withText(R.string.plugin_card_info)).perform(click());
                    onView(withText(R.string.plugin_storage_clear)).perform(click());
                    onView(allOf(withId(android.R.id.button1), withText(R.string.plugin_storage_clear))).perform(click());
                    long deadline = android.os.SystemClock.uptimeMillis() + 5000;
                    while (data.exists() && android.os.SystemClock.uptimeMillis() < deadline) {
                        android.os.SystemClock.sleep(40);
                    }
                    assertFalse(data.exists());
                    assertEquals(uid, db.getPluginUIDByPackageName(packageName));
                }
            } finally {
                db.deletePluginEntry(uid);
                com.akansh.sharex.server.PluginStorage.clear(context, packageName);
            }
        }
    }

    private static final String CATALOG = "[{\"name\":\"Test Plugin\","
            + "\"package\":\"sharex.test.plugin\",\"description\":\"Test\","
            + "\"author\":\"Test\",\"version\":\"v3.0.0\",\"versionCode\":3}]";

    @Test
    public void searchOpensFromHeaderAndClosesOnBack() {
        try (ActivityScenario<PluginsActivity> scenario = ActivityScenario.launch(PluginsActivity.class)) {
            scenario.onActivity(activity -> {
                androidx.appcompat.widget.SearchView search = activity.findViewById(R.id.plugins_search);
                assertEquals(android.view.View.GONE, activity.findViewById(R.id.plugins_search_row).getVisibility());
                activity.findViewById(R.id.plugins_search_button).performClick();
                assertEquals(android.view.View.VISIBLE, activity.findViewById(R.id.plugins_search_row).getVisibility());
                search.setQuery("notes", false);
                assertTrue(activity.isSearching());
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertEquals(android.view.View.GONE, activity.findViewById(R.id.plugins_search_row).getVisibility());
                assertFalse(activity.isSearching());
            });
        }
    }

    @Test
    public void screenshotViewerOpensSelectedImageAndSwipesBothWays() {
        android.content.Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        android.content.Intent intent = new android.content.Intent(context, ScreenshotActivity.class)
                .putExtra("package", "sharex.dropboard.plugin")
                .putStringArrayListExtra("paths", new ArrayList<>(java.util.Arrays.asList(
                        "sharex_store_gallery/desktop.png", "sharex_store_gallery/mobile.png")))
                .putExtra("selected", 1);
        try (ActivityScenario<ScreenshotActivity> scenario = ActivityScenario.launch(intent)) {
            onView(withId(R.id.screenshot_position)).check(
                    androidx.test.espresso.assertion.ViewAssertions.matches(withText("2 of 2")));
            onView(withId(R.id.screenshot_pages)).perform(androidx.test.espresso.action.ViewActions.swipeRight());
            onView(withId(R.id.screenshot_position)).check(
                    androidx.test.espresso.assertion.ViewAssertions.matches(withText("1 of 2")));
            onView(withId(R.id.screenshot_pages)).perform(androidx.test.espresso.action.ViewActions.swipeLeft());
            onView(withId(R.id.screenshot_position)).check(
                    androidx.test.espresso.assertion.ViewAssertions.matches(withText("2 of 2")));
        }
    }

    @Test
    public void detailsRenderMarkdownAndRestrictGalleryPaths() {
        assertEquals("sharex_store_gallery/Screenshot 1.png",
                PluginDetailsActivity.galleryPath("./sharex_store_gallery/Screenshot%201.png"));
        assertNull(PluginDetailsActivity.galleryPath("sharex_store_gallery/../outside.png"));
        assertNull(PluginDetailsActivity.galleryPath("https://example.com/sharex_store_gallery/test.png"));
        assertNull(PluginDetailsActivity.galleryPath("outside.png"));
        try (ActivityScenario<PluginsActivity> scenario = ActivityScenario.launch(PluginsActivity.class)) {
            scenario.onActivity(activity -> {
                android.text.Spanned text = io.noties.markwon.Markwon.create(activity)
                        .toMarkdown("# Plugin\n\n**Details**");
                assertTrue(text.toString().contains("Details"));
                assertFalse(text.toString().contains("**"));
                assertTrue(text.getSpans(0, text.length(), Object.class).length > 0);
            });
        }
    }

    @Test
    public void coldStoreRefreshesWhenCatalogArrivesAndCacheCallbackRunsOnMainThread() throws Exception {
        AtomicReference<File> catalogFile = new AtomicReference<>();
        AtomicReference<File> timestampFile = new AtomicReference<>();
        AtomicReference<byte[]> previousCatalog = new AtomicReference<>();
        AtomicReference<byte[]> previousTimestamp = new AtomicReference<>();
        AtomicBoolean backedUp = new AtomicBoolean();
        CountDownLatch callback = new CountDownLatch(1);
        AtomicBoolean callbackSucceeded = new AtomicBoolean();
        AtomicBoolean callbackOnMainThread = new AtomicBoolean();

        try (ActivityScenario<PluginsActivity> scenario = ActivityScenario.launch(PluginsActivity.class)) {
            scenario.onActivity(activity -> {
                PluginsManager manager = new PluginsManager(activity, activity, new Utils(activity));
                File catalog = new File(manager.getPlugins_dir(), Constants.APPS_CONFIG);
                File timestamp = new File(manager.getPlugins_dir(), "last_fetch_timestamp.txt");
                catalogFile.set(catalog);
                timestampFile.set(timestamp);
                try {
                    previousCatalog.set(catalog.exists() ? Files.readAllBytes(catalog.toPath()) : null);
                    previousTimestamp.set(timestamp.exists() ? Files.readAllBytes(timestamp.toPath()) : null);
                    backedUp.set(true);
                    Files.deleteIfExists(catalog.toPath());

                    PluginsStore store = new PluginsStore(activity, activity, manager);
                    // Completion can arrive before the Store view exists.
                    store.updatePluginStore();
                    assertTrue(store.getPluginsListFromJson(catalog).isEmpty());
                    activity.getSupportFragmentManager().beginTransaction()
                            .add(android.R.id.content, store, "catalog-test").commitNow();
                    RecyclerView list = store.requireView().findViewById(R.id.storePluginsList);
                    assertEquals(0, list.getAdapter().getItemCount());

                    Files.write(catalog.toPath(), CATALOG.getBytes(StandardCharsets.UTF_8));
                    store.updatePluginStore();
                    assertEquals(1, list.getAdapter().getItemCount());

                    Files.write(catalog.toPath(), "invalid json".getBytes(StandardCharsets.UTF_8));
                    store.updatePluginStore();
                    assertEquals(0, list.getAdapter().getItemCount());

                    Files.write(catalog.toPath(), CATALOG.getBytes(StandardCharsets.UTF_8));
                    Files.write(timestamp.toPath(), String.valueOf(System.currentTimeMillis() / 1000L)
                            .getBytes(StandardCharsets.UTF_8));
                    manager.fetchPluginAppsFile(false, success -> {
                        callbackSucceeded.set(success);
                        callbackOnMainThread.set(Looper.myLooper() == Looper.getMainLooper());
                        store.updatePluginStore();
                        callback.countDown();
                    });
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            assertTrue("Catalog completion callback was not delivered", callback.await(5, TimeUnit.SECONDS));
            assertTrue(callbackSucceeded.get());
            assertTrue(callbackOnMainThread.get());
            scenario.onActivity(activity -> {
                PluginsStore store = (PluginsStore) activity.getSupportFragmentManager()
                        .findFragmentByTag("catalog-test");
                RecyclerView list = store.requireView().findViewById(R.id.storePluginsList);
                assertEquals(1, list.getAdapter().getItemCount());
            });
        } finally {
            if (backedUp.get()) {
                restore(catalogFile.get(), previousCatalog.get());
                restore(timestampFile.get(), previousTimestamp.get());
            }
        }
    }

    private static void restore(File file, byte[] contents) throws Exception {
        if (contents == null) {
            Files.deleteIfExists(file.toPath());
        } else {
            Files.write(file.toPath(), contents);
        }
    }
}
