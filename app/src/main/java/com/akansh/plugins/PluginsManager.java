package com.akansh.plugins;

import android.app.Activity;
import android.content.Context;
import android.util.Base64;
import android.util.AtomicFile;
import android.util.Log;

import androidx.annotation.NonNull;

import com.akansh.sharex.common.Constants;
import com.akansh.sharex.common.Utils;
import com.akansh.plugins.common.Plugin;
import com.akansh.plugins.common.PluginInstallStatus;
import com.akansh.plugins.common.PluginsManagerPluginStatusListener;
import com.akansh.plugins.common.InstallStatus;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.FileUtils;
import org.json.JSONException;
import org.json.JSONArray;
import org.json.JSONObject;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class PluginsManager {
    private static final Object INSTALL_LOCK = new Object();
    private static final OkHttpClient STORE_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS).build();
    private static boolean recoveredTempFiles;

    Activity activity;
    Context ctx;
    Utils utils;
    File plugins_dir;

    PluginsManagerPluginStatusListener pluginsManagerPluginStatusListener;

    public PluginsManager(Activity activity, Context ctx, Utils utils) {
        this.activity = activity;
        this.ctx = ctx;
        this.utils = utils;
        plugins_dir=new File(String.format("/data/data/%s/plugins",activity.getPackageName()));
        if(!plugins_dir.exists()) {
            plugins_dir.mkdir();
        }
    }

    public File getPlugins_dir() {
        return plugins_dir;
    }

    public void setPluginsManagerPluginStatusListener(PluginsManagerPluginStatusListener pluginsManagerPluginStatusListener) {
        this.pluginsManagerPluginStatusListener = pluginsManagerPluginStatusListener;
    }

    public static void reclaimTempFiles(Context context) {
        synchronized (INSTALL_LOCK) {
            if (recoveredTempFiles) return;
            File[] archives = context.getCacheDir().listFiles(
                    (dir, name) -> name.matches("plugin-import-[0-9]+\\.zip"));
            if (archives != null) {
                for (File archive : archives) archive.delete();
            }
            File pluginDir = new File(context.getApplicationInfo().dataDir, "plugins");
            File[] imports = pluginDir.listFiles((dir, name) -> name.matches("\\.import-[0-9]+"));
            if (imports != null) {
                for (File folder : imports) {
                    if (!java.nio.file.Files.isSymbolicLink(folder.toPath())) {
                        new Utils(context).deleteDirectory(folder);
                    }
                }
            }
            recoveredTempFiles = true;
        }
    }

    /** Installs a selected ZIP only after the UI has obtained the user's trust confirmation. */
    public PluginInstallStatus installPluginZip(android.net.Uri uri) {
        File archive = null;
        try {
            reclaimTempFiles(ctx);
            archive = File.createTempFile("plugin-import-", ".zip", ctx.getCacheDir());
            try (java.io.InputStream input = ctx.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(archive)) {
                if (input == null) throw new IOException("Cannot read selected ZIP");
                PluginArchive.copyArchive(input, output);
            }
            return installArchive(archive, null);
        } catch (Exception error) {
            return installFailure("Cannot install ZIP", error);
        } finally {
            if (archive != null) archive.delete();
        }
    }

    private PluginInstallStatus installArchive(File archive, String storePackage) throws Exception {
        File staged = java.nio.file.Files.createTempDirectory(plugins_dir.toPath(), ".import-").toFile();
        try {
            JSONObject config = PluginArchive.extract(archive, staged);
            String packageName = config.getString("package");
            if (storePackage != null && !storePackage.equals(packageName)) {
                throw new IOException("Downloaded plugin package does not match the catalog");
            }
            return registerPlugin(staged, config, packageName, storePackage != null);
        } finally {
            if (staged.exists()) utils.deleteDirectory(staged);
        }
    }

    private PluginInstallStatus registerPlugin(File staged, JSONObject config, String packageName,
                                               boolean fromStore) throws Exception {
        synchronized (INSTALL_LOCK) {
            File backup = null;
            File destination = null;
            boolean published = false;
            boolean committed = false;
            try (PluginsDBHelper database = new PluginsDBHelper(ctx)) {
                int version = config.getInt("versionCode");
                String installedUid = database.getPluginUIDByPackageName(packageName);
                boolean updating = installedUid != null;
                if (fromStore && updating && version <= database.getPluginVersionCodeByPackageName(packageName)) {
                    return new PluginInstallStatus("Plugin is already up to date", false, InstallStatus.INSTALL);
                }
                String uid = updating ? installedUid : packageName.replace('.', '-');
                destination = new File(plugins_dir, uid);
                if (destination.exists()) {
                    File previous = new File(plugins_dir, ".backup-" + java.util.UUID.randomUUID());
                    if (!destination.renameTo(previous)) throw new IOException("Cannot prepare plugin update");
                    backup = previous;
                }
                if (!staged.renameTo(destination)) throw new IOException("Cannot install plugin files");
                published = true;
                Plugin plugin = new Plugin(uid, config.getString("name"), packageName, config.getString("description"),
                        config.getString("author"), config.getString("version"), version);
                boolean saved = updating ? database.updatePlugin(plugin) : database.insertPlugin(plugin);
                if (!saved) throw new IOException("Cannot register plugin");
                committed = true;
                return new PluginInstallStatus(updating ? "Plugin updated" : "Plugin installed", false,
                        updating ? InstallStatus.UPDATE : InstallStatus.INSTALL);
            } finally {
                if (published && !committed) utils.deleteDirectory(destination);
                if (backup != null) {
                    if (committed) utils.deleteDirectory(backup);
                    else if (!backup.renameTo(destination)) Log.e(Constants.LOG_TAG, "Cannot restore plugin backup");
                }
            }
        }
    }

    private PluginInstallStatus installFailure(String message, Exception error) {
        Log.w(Constants.LOG_TAG, message, error);
        return new PluginInstallStatus(message + ": " + error.getMessage(), true, InstallStatus.UNKNOWN);
    }

    public boolean uninstallPlugin(String uid) {
        synchronized (INSTALL_LOCK) {
            try (PluginsDBHelper pluginsDBHelper = new PluginsDBHelper(ctx)) {
                boolean res = utils.deleteDirectory(new File(plugins_dir, uid));
                if (res) pluginsDBHelper.deletePluginEntry(uid);
                return res;
            } catch (Exception error) {
                Log.w(Constants.LOG_TAG, "Cannot uninstall plugin", error);
                return false;
            }
        }
    }

    public void fetchPluginAppsFile() {
        fetchPluginAppsFile(false, null);
    }

    public interface CatalogFetchListener {
        void onCatalogFetched(boolean success);
    }

    public void fetchPluginAppsFile(boolean forceRefresh, CatalogFetchListener listener) {
        new Thread(() -> {
            File appsConfig = new File(plugins_dir, Constants.APPS_CONFIG);
            File tstamp_file = new File(plugins_dir, "last_fetch_timestamp.txt");
            boolean cacheFresh = false;
            try {
                long unixTimestamp = System.currentTimeMillis() / 1000L;
                if (appsConfig.exists() && tstamp_file.exists()) {
                    String tstamp = FileUtils.readFileToString(tstamp_file, "UTF-8");
                    long last_fetch_timestamp = Long.parseLong(tstamp);
                    long age = unixTimestamp - last_fetch_timestamp;
                    cacheFresh = age >= 0 && age < 24 * 60 * 60;
                    // A corrupt cache must not suppress the next fetch.
                    validatePluginCatalog(FileUtils.readFileToString(appsConfig, "UTF-8"));
                }
            }catch (Exception e) {
                cacheFresh = false;
                Log.d(Constants.LOG_TAG, "Unable to read plugin catalog cache", e);
            }
            if (cacheFresh && !forceRefresh) {
                notifyCatalogFetched(listener, true);
                return;
            }
            String appListJsonUrl = "https://api.github.com/repos/akanshSirohi/ShareX-Plugins/contents/" + Constants.APPS_CONFIG;
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .callTimeout(20, TimeUnit.SECONDS)
                    .build();
            Request request = new Request.Builder()
                    .url(appListJsonUrl)
                    .build();
            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    Log.e(Constants.LOG_TAG, "Plugin catalog download failed", e);
                    notifyCatalogFetched(listener, false);
                }

                @Override
                public void onResponse(Call call, Response response) {
                    try (Response catalogResponse = response) {
                        if (!catalogResponse.isSuccessful() || catalogResponse.body() == null) {
                            throw new IOException("Plugin catalog HTTP " + catalogResponse.code());
                        }
                        String resp = response.body().string();
                        JSONObject pluginConfigObject = new JSONObject(resp);
                        String encoded_resp = pluginConfigObject.getString("content");
                        encoded_resp = encoded_resp.replace("\n", "");
                        byte[] decodedBytes = Base64.decode(encoded_resp, Base64.DEFAULT);

                        // decodedString contains the contents of the apps.json file
                        String decodedString = new String(decodedBytes, StandardCharsets.UTF_8);
                        validatePluginCatalog(decodedString);
                        // Preserve the previous catalog if writing the replacement fails.
                        AtomicFile catalog = new AtomicFile(appsConfig);
                        FileOutputStream output = null;
                        try {
                            output = catalog.startWrite();
                            output.write(decodedString.getBytes(StandardCharsets.UTF_8));
                            catalog.finishWrite(output);
                        } catch (Exception e) {
                            catalog.failWrite(output);
                            throw e;
                        }
                        // Only a successful fetch advances the cache timestamp.
                        try (FileWriter writer = new FileWriter(tstamp_file)) {
                            writer.write(String.valueOf(System.currentTimeMillis() / 1000L));
                        }
                        notifyCatalogFetched(listener, true);
                    } catch (Exception e) {
                        Log.e(Constants.LOG_TAG, "Unable to save plugin catalog", e);
                        notifyCatalogFetched(listener, false);
                    }
                }
            });
        }).start();
    }

    private static void validatePluginCatalog(String json) throws JSONException {
        JSONArray plugins = new JSONArray(json);
        for (int i = 0; i < plugins.length(); i++) {
            JSONObject plugin = plugins.getJSONObject(i);
            plugin.getString("name");
            plugin.getString("package");
            plugin.getString("description");
            plugin.getString("author");
            plugin.getString("version");
            plugin.getInt("versionCode");
        }
    }

    private void notifyCatalogFetched(CatalogFetchListener listener, boolean success) {
        if (listener != null) {
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    listener.onCatalogFetched(success);
                }
            });
        }
    }

    public void downloadPlugin(String packageName) {
        String url = String.format("https://api.github.com/repos/akanshSirohi/ShareX-Plugins/contents/%s/sharex_dist/%s.zip",
                packageName, packageName);
        Request request = new Request.Builder().url(url)
                .addHeader("Accept", "application/vnd.github.v3.raw").build();
        STORE_CLIENT.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException error) {
                notifyInstallFinished(installFailure("Plugin download failed", error));
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                File archive = null;
                PluginInstallStatus result;
                try (Response download = response) {
                    okhttp3.ResponseBody body = download.body();
                    if (!download.isSuccessful() || body == null) throw new IOException("HTTP " + download.code());
                    if (body.contentLength() > PluginArchive.MAX_ZIP_BYTES) {
                        throw new IOException("Plugin ZIP must be at most 25 MB");
                    }
                    reclaimTempFiles(ctx);
                    archive = File.createTempFile("plugin-import-", ".zip", ctx.getCacheDir());
                    try (java.io.InputStream input = body.byteStream(); FileOutputStream output = new FileOutputStream(archive)) {
                        PluginArchive.copyArchive(input, output);
                    }
                    result = installArchive(archive, packageName);
                } catch (Exception error) {
                    result = installFailure("Plugin installation failed", error);
                } finally {
                    if (archive != null) archive.delete();
                }
                notifyInstallFinished(result);
            }
        });
    }

    private void notifyInstallFinished(PluginInstallStatus result) {
        activity.runOnUiThread(() -> {
            if (pluginsManagerPluginStatusListener != null) {
                pluginsManagerPluginStatusListener.onPluginInstallFinished(result);
            }
        });
    }
}
