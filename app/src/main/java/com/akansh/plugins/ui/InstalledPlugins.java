package com.akansh.plugins.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.format.Formatter;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.akansh.sharex.common.Constants;
import com.akansh.sharex.R;
import com.akansh.sharex.common.Utils;
import com.akansh.sharex.server.PluginStorage;
import com.akansh.sharex.server.ServerService;
import com.akansh.plugins.InstalledPluginsAdapter;
import com.akansh.plugins.common.Plugin;
import com.akansh.plugins.PluginsDBHelper;
import com.akansh.plugins.PluginsManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;

public class InstalledPlugins extends Fragment {

    Context ctx;
    Activity activity;
    View empty_plugins_list;
    private final Handler viewHandler = new Handler(android.os.Looper.getMainLooper());
    private final Runnable checkUpdates = this::checkPluginsUpdates;
    InstalledPluginsAdapter installedPluginsAdapter;
    PluginsManager pluginsManager;

    HashMap<String, Integer> apps_config =  new HashMap<>();
    ArrayList<Plugin> installedPluginsList;
    PluginsDBHelper pluginsDBHelper;
    InstalledPluginsActionListener installedPluginsActionListener;

    public InstalledPlugins() {
        // Required by FragmentManager when restoring this screen.
    }

    public InstalledPlugins(Context ctx, Activity activity, PluginsManager pluginsManager) {
        configure(ctx, activity, pluginsManager);
    }

    void configure(Context ctx, Activity activity, PluginsManager pluginsManager) {
        this.ctx = ctx;
        this.activity = activity;
        this.pluginsManager = pluginsManager;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        ensureDependencies();
        View view = inflater.inflate(R.layout.plugins_installed_layout, container, false);
        RecyclerView pluginsListView = view.findViewById(R.id.installedPluginsList);
        empty_plugins_list = view.findViewById(R.id.empty_plugins_list);
        view.findViewById(R.id.plugins_browse_store).setOnClickListener(v ->
                ((PluginsActivity) requireActivity()).openStore());
        pluginsListView.setLayoutManager(new LinearLayoutManager(ctx));
        pluginsDBHelper = new PluginsDBHelper(ctx);
        installedPluginsList = pluginsDBHelper.getInstalledPlugins();
        installedPluginsAdapter = new InstalledPluginsAdapter(ctx, installedPluginsList);
        installedPluginsAdapter.setListener(new InstalledPluginsAdapter.InstalledPluginsActionListener() {
            @Override
            public void onOpenPlugin(Plugin plugin) {
                ((PluginsActivity) requireActivity()).openPlugin(plugin, false);
            }

            @Override
            public void onPluginInfo(Plugin plugin) {
                showPluginInfo(plugin);
            }

            @Override
            public void onUninstallPlugin(Plugin plugin) {
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.plugin_uninstall_action)
                        .setMessage(getString(R.string.plugin_uninstall_confirm, plugin.getPlugin_name()))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.plugin_uninstall_action, (dialog, which) -> {
                            if (installedPluginsActionListener != null) {
                                installedPluginsActionListener.onPluginUninstallStarted();
                            }
                            if (pluginsManager.uninstallPlugin(plugin.getPlugin_uid())) {
                                updatePluginsList();
                            } else {
                                Toast.makeText(ctx, R.string.plugin_uninstall_failed, Toast.LENGTH_LONG).show();
                            }
                            if (installedPluginsActionListener != null) {
                                installedPluginsActionListener.onPluginUninstalled();
                            }
                        }).show();
            }

            @Override
            public void onUpdatePlugin(Plugin plugin) {
                pluginsManager.downloadPlugin(plugin.getPlugin_package_name());
                if(installedPluginsActionListener != null) {
                    installedPluginsActionListener.onPluginUpdateStarted();
                }
            }

            @Override
            public boolean onPluginStatusChange(Plugin plugin, boolean enabled) {
                if (!pluginsDBHelper.changeStatus(plugin.getPlugin_uid(), enabled)) {
                    Toast.makeText(ctx, R.string.plugin_setting_failed, Toast.LENGTH_LONG).show();
                    return false;
                }
                plugin.setPlugin_enabled(enabled);
                return true;
            }

            @Override
            public void onPluginPermissionChange(Plugin plugin, boolean required) {
                if (required) {
                    setPermissionRequired(plugin, true);
                    return;
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.plugin_permission_disable_title)
                        .setMessage(getString(R.string.plugin_permission_disable_message, plugin.getPlugin_name()))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.plugin_permission_disable_action,
                                (dialog, which) -> setPermissionRequired(plugin, false))
                        .show();
            }

            @Override
            public void onPluginExternalLinkClick(String uid) {
                Utils utils = new Utils(ctx);
                if(utils.isServiceRunning(ServerService.class)) {
                    Log.d(Constants.LOG_TAG, utils.loadString(Constants.SERVER_URL) + "/SharexApp/" + uid);
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(utils.loadString(Constants.SERVER_URL) + "/SharexApp/" + uid + "/"));
                    if (intent.resolveActivity(ctx.getPackageManager()) != null) {
                        startActivity(intent);
                    } else {
                        Toast.makeText(ctx, ctx.getString(R.string.no_browser_available_to_open_the_url), Toast.LENGTH_LONG).show();
                    }
                }else{
                    Toast.makeText(ctx, ctx.getString(R.string.start_sharex_first), Toast.LENGTH_LONG).show();
                }
            }
        });
        pluginsListView.setAdapter(installedPluginsAdapter);
        applySearch();
        if (!installedPluginsList.isEmpty()) {
            viewHandler.postDelayed(checkUpdates, 3000);
        }
        return view;
    }

    private void setPermissionRequired(Plugin plugin, boolean required) {
        if (pluginsDBHelper == null) return;
        if (pluginsDBHelper.changePermissionRequired(plugin.getPlugin_uid(), required)) {
            updatePluginsList();
        } else {
            Toast.makeText(ctx, R.string.plugin_setting_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void showPluginInfo(Plugin plugin) {
        AlertDialog info = new AlertDialog.Builder(requireContext())
                .setTitle(plugin.getPlugin_name())
                .setMessage(infoMessage(plugin, ctx.getString(R.string.plugin_storage_loading)))
                .setNeutralButton(R.string.plugin_storage_clear, null)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        info.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view ->
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.plugin_storage_clear)
                        .setMessage(getString(R.string.plugin_storage_confirm, plugin.getPlugin_name()))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.plugin_storage_clear, (dialog, which) ->
                                refreshPluginStorage(plugin, info, true))
                        .show());
        refreshPluginStorage(plugin, info, false);
    }

    private String infoMessage(Plugin plugin, String storageStatus) {
        return plugin.getPlugin_package_name() + "\n" + ctx.getString(R.string.plugin_card_metadata,
                plugin.getPlugin_author(), plugin.getPlugin_version()) + "\n\n" + storageStatus;
    }

    private void refreshPluginStorage(Plugin plugin, AlertDialog info, boolean clear) {
        info.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        if (clear) info.setMessage(infoMessage(plugin, ctx.getString(R.string.plugin_storage_clearing)));
        new Thread(() -> {
            boolean cleared = false;
            if (clear) {
                try {
                    PluginStorage.clear(ctx, plugin.getPlugin_package_name());
                    cleared = true;
                } catch (IOException | IllegalArgumentException error) {
                    Log.w(Constants.LOG_TAG, "Could not clear plugin storage", error);
                }
            }
            long size;
            try {
                size = PluginStorage.sizeBytes(ctx, plugin.getPlugin_package_name());
            } catch (IOException | IllegalArgumentException error) {
                Log.w(Constants.LOG_TAG, "Could not measure plugin storage", error);
                size = -1;
            }
            long bytes = size;
            boolean success = cleared;
            viewHandler.post(() -> {
                if (!isAdded() || activity.isFinishing() || activity.isDestroyed()) return;
                if (clear) {
                    Toast.makeText(ctx, success ? R.string.plugin_storage_cleared : R.string.plugin_storage_failed,
                            Toast.LENGTH_LONG).show();
                }
                if (!info.isShowing()) return;
                String status = bytes < 0 ? ctx.getString(R.string.plugin_storage_unavailable)
                        : ctx.getString(R.string.plugin_storage_size, Formatter.formatFileSize(ctx, bytes));
                info.setMessage(infoMessage(plugin, status));
                info.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(bytes != 0);
            });
        }, "ShareX-PluginStorage").start();
    }

    private void ensureDependencies() {
        if (getActivity() != null && ctx == null) {
            activity = getActivity();
            ctx = activity.getApplicationContext();
            ((PluginsActivity) activity).configureInstalledPlugins(this);
        }
    }

    public void checkPluginsEmpty() {
        if (installedPluginsAdapter == null || empty_plugins_list == null) {
            return;
        }
        applySearch();
    }

    public void checkPluginsUpdates() {
        if (getView() == null || installedPluginsAdapter == null || pluginsManager == null) return;
        File filePath = new File(pluginsManager.getPlugins_dir(), Constants.APPS_CONFIG);
        if(filePath.exists()) {
            StringBuilder stringBuilder = new StringBuilder();
            String line;
            BufferedReader in;
            try {
                apps_config.clear();
                in = new BufferedReader(new FileReader(filePath));
                while ((line = in.readLine()) != null) stringBuilder.append(line);
                String apps_json = stringBuilder.toString();
                JSONArray jsonArray = new JSONArray(apps_json);
                for (int i = 0; i < jsonArray.length(); i++) {
                    JSONObject jsonObject = jsonArray.getJSONObject(i);
                    String package_name = jsonObject.getString("package");
                    int version_code = jsonObject.getInt("versionCode");
                    apps_config.put(package_name, version_code);
                }
                installedPluginsAdapter.setApps_config(apps_config);
                installedPluginsAdapter.notifyDataSetChanged();
            } catch (Exception e) {
            }
        }
    }

    public void updatePluginsList() {
        if (getView() == null || pluginsDBHelper == null || installedPluginsAdapter == null) return;
        installedPluginsList = pluginsDBHelper.getInstalledPlugins();
        checkPluginsEmpty();
    }

    void applySearch() {
        if (installedPluginsAdapter == null || empty_plugins_list == null) return;
        PluginsActivity host = (PluginsActivity) requireActivity();
        ArrayList<Plugin> matches = new ArrayList<>();
        for (Plugin plugin : installedPluginsList) if (host.matchesSearch(plugin)) matches.add(plugin);
        installedPluginsAdapter.updateInstalledPluginsList(matches);
        empty_plugins_list.setVisibility(matches.isEmpty() && !host.isSearching() ? View.VISIBLE : View.GONE);
        ((View) empty_plugins_list.getParent()).findViewById(R.id.installed_search_empty)
                .setVisibility(matches.isEmpty() && host.isSearching() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        viewHandler.removeCallbacks(checkUpdates);
        if (pluginsDBHelper != null) pluginsDBHelper.close();
        pluginsDBHelper = null;
        installedPluginsAdapter = null;
        empty_plugins_list = null;
        super.onDestroyView();
    }

    public boolean isPluginsEmpty() {
        return installedPluginsList.isEmpty();
    }

    public void setInstalledPluginsActionListener(InstalledPluginsActionListener installedPluginsActionListener) {
        this.installedPluginsActionListener = installedPluginsActionListener;
    }

    public interface InstalledPluginsActionListener {
        void onPluginUpdateStarted();
        void onPluginUninstalled();
        void onPluginUninstallStarted();
    }
}
