package com.akansh.plugins.ui;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import android.app.ProgressDialog;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import com.akansh.sharex.common.Constants;
import com.akansh.sharex.R;
import com.akansh.sharex.common.EdgeToEdge;
import com.akansh.sharex.common.Utils;
import com.akansh.plugins.common.PluginInstallStatus;
import com.akansh.plugins.PluginsManager;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;

public class PluginsActivity extends AppCompatActivity {

    TabLayout tabLayout;
    ViewPager2 viewPager;

    private final String[] titles = new String[]{"Installed", "Store"};

    InstalledPlugins installedPlugins;
    PluginsStore pluginsStore;
    private PluginsManager pluginsManager;
    ProgressDialog progress;
    boolean catalogFetchInProgress;
    private String search = "";
    private androidx.appcompat.widget.SearchView searchView;
    private final androidx.activity.result.ActivityResultLauncher<android.content.Intent> details =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            activeInstalledPlugins().updatePluginsList();
                            activePluginsStore().updatePluginStore();
                        }
                    });
    private final androidx.activity.result.ActivityResultLauncher<String[]> zipPicker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle(R.string.plugin_zip_warning_title)
                        .setMessage(R.string.plugin_zip_warning)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.plugin_zip_trust_install, (dialog, which) -> {
                            showLoading(getString(R.string.plugin_zip_installing), new Utils(this));
                            new Thread(() -> {
                                PluginInstallStatus result = getPluginsManager().installPluginZip(uri);
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    hideLoading();
                                    Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                                    if (!result.error) {
                                        InstalledPlugins installed = activeInstalledPlugins();
                                        if (installed.getView() != null) { installed.updatePluginsList(); installed.checkPluginsEmpty(); }
                                        if (activePluginsStore().getView() != null) activePluginsStore().updatePluginStore();
                                        viewPager.setCurrentItem(0, false);
                                    }
                                });
                            }, "ShareX-PluginImport").start();
                        }).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_plugins);
        EdgeToEdge.apply(this, findViewById(R.id.plugins_root));
        findViewById(R.id.plugins_back).setOnClickListener(view -> finish());
        tabLayout = findViewById(R.id.tabLayout);
        viewPager = findViewById(R.id.viewPager);
        findViewById(R.id.plugins_more).setOnClickListener(this::showOptions);
        // Setup Plugins
        Utils utils = new Utils(this);
        pluginsManager = new PluginsManager(this, this, utils);
        installedPlugins = new InstalledPlugins(getApplicationContext(), this, pluginsManager);
        configureInstalledPlugins(installedPlugins);
        pluginsStore = new PluginsStore(getApplicationContext(), this, pluginsManager);
        configurePluginsStore(pluginsStore);
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                InstalledPlugins installed = activeInstalledPlugins();
                if(position == 0) {
                    installed.checkPluginsEmpty();
                } else if (position == 1) {
                    refreshCatalog();
                }
                super.onPageSelected(position);
            }
        });

        pluginsManager.setPluginsManagerPluginStatusListener(result -> {
            if (isFinishing() || isDestroyed()) return;
            hideLoading();
            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
            if (!result.error) {
                InstalledPlugins installed = activeInstalledPlugins();
                if (installed.getView() != null) {
                    installed.updatePluginsList();
                    installed.checkPluginsEmpty();
                }
                if (activePluginsStore().getView() != null) activePluginsStore().updatePluginStore();
            }
        });

        // Initialize fragment instances before attaching the pager. ViewPager2 can
        // request its initial fragments as soon as its adapter is installed.
        viewPager.setAdapter(new ViewPagerFragmentStateAdapter(this));
        new TabLayoutMediator(tabLayout, viewPager, true, false,
                (tab, position) -> tab.setText(titles[position])).attach();
        searchView = findViewById(R.id.plugins_search);
        searchView.setOnQueryTextListener(new androidx.appcompat.widget.SearchView.OnQueryTextListener() {
            @Override public boolean onQueryTextSubmit(String query) {
                searchView.clearFocus();
                return true;
            }
            @Override public boolean onQueryTextChange(String value) {
                search = value.trim().toLowerCase(java.util.Locale.ROOT);
                activePluginsStore().applySearch();
                activeInstalledPlugins().applySearch();
                return true;
            }
        });
        View header = findViewById(R.id.plugins_header);
        View searchRow = findViewById(R.id.plugins_search_row);
        android.widget.TextView query = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        query.setTextColor(getColor(R.color.txt_color));
        query.setHintTextColor(getColor(R.color.txt_color_secondary));
        query.setTextSize(16);
        androidx.activity.OnBackPressedCallback closeSearch = new androidx.activity.OnBackPressedCallback(false) {
            @Override public void handleOnBackPressed() {
                searchView.clearFocus();
                searchView.setQuery("", false);
                searchRow.setVisibility(View.GONE);
                header.setVisibility(View.VISIBLE);
                setEnabled(false);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, closeSearch);
        findViewById(R.id.plugins_search_back).setOnClickListener(view -> closeSearch.handleOnBackPressed());
        findViewById(R.id.plugins_search_button).setOnClickListener(view -> {
            header.setVisibility(View.GONE);
            searchRow.setVisibility(View.VISIBLE);
            closeSearch.setEnabled(true);
            searchView.setIconified(false);
        });
        if (savedInstanceState != null && savedInstanceState.containsKey("plugin_search_query")) {
            header.setVisibility(View.GONE);
            searchRow.setVisibility(View.VISIBLE);
            searchView.setQuery(savedInstanceState.getString("plugin_search_query"), false);
            closeSearch.setEnabled(true);
        }
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (findViewById(R.id.plugins_search_row).getVisibility() == View.VISIBLE) {
            outState.putString("plugin_search_query", searchView.getQuery().toString());
        }
    }

    void openStore() {
        viewPager.setCurrentItem(1, false);
    }

    private void showOptions(View anchor) {
        androidx.appcompat.widget.PopupMenu options = new androidx.appcompat.widget.PopupMenu(this, anchor);
        options.getMenu().add(R.string.plugin_store_refresh).setEnabled(!catalogFetchInProgress)
                .setOnMenuItemClickListener(item -> {
                    if (viewPager.getCurrentItem() != 1) openStore();
                    else refreshCatalog();
                    return true;
                });
        options.getMenu().add(R.string.plugin_zip_install).setOnMenuItemClickListener(item -> {
            zipPicker.launch(new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
            return true;
        });
        options.getMenu().add(R.string.plugin_development_settings).setOnMenuItemClickListener(item -> {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(R.string.plugin_development_settings)
                    .setMessage(R.string.plugin_development_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.plugin_development_open_settings, (dialog, which) -> startActivity(
                            new android.content.Intent(this, com.akansh.sharex.ui.MainActivity.class)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    .putExtra("open_settings", true))).show();
            return true;
        });
        options.show();
    }

    private void refreshCatalog() {
        if (catalogFetchInProgress || isFinishing() || isDestroyed()) return;
        catalogFetchInProgress = true;
        findViewById(R.id.plugins_catalog_progress).setVisibility(View.VISIBLE);
        pluginsManager.fetchPluginAppsFile(true, success -> {
            catalogFetchInProgress = false;
            if (isFinishing() || isDestroyed()) return;
            findViewById(R.id.plugins_catalog_progress).setVisibility(View.INVISIBLE);
            activePluginsStore().updatePluginStore();
            activeInstalledPlugins().checkPluginsUpdates();
            if (!success) Toast.makeText(this, R.string.plugin_store_refresh_failed, Toast.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onDestroy() {
        hideLoading();
        super.onDestroy();
    }

    void configureInstalledPlugins(InstalledPlugins fragment) {
        fragment.configure(getApplicationContext(), this, getPluginsManager());
        fragment.setInstalledPluginsActionListener(new InstalledPlugins.InstalledPluginsActionListener() {
            @Override
            public void onPluginUpdateStarted() {
                showLoading("Updating plugin, please wait...", new Utils(PluginsActivity.this));
            }

            @Override
            public void onPluginUninstallStarted() {
                showLoading("Uninstalling plugin, please wait...", new Utils(PluginsActivity.this));
            }

            @Override
            public void onPluginUninstalled() {
                activePluginsStore().updatePluginStore();
                hideLoading();
            }
        });
    }

    void configurePluginsStore(PluginsStore fragment) {
        fragment.configure(getApplicationContext(), this, getPluginsManager());
    }

    void openPlugin(com.akansh.plugins.common.Plugin plugin, boolean fromStore) {
        details.launch(PluginDetailsActivity.intent(this, plugin, fromStore));
    }

    boolean isSearching() { return !search.isEmpty(); }

    boolean matchesSearch(com.akansh.plugins.common.Plugin plugin) {
        return java.util.stream.Stream.of(plugin.getPlugin_name(), plugin.getPlugin_package_name(),
                        plugin.getPlugin_author(), plugin.getPlugin_description())
                .anyMatch(value -> value != null && value.toLowerCase(java.util.Locale.ROOT).contains(search));
    }

    private PluginsStore activePluginsStore() {
        Fragment fragment = getSupportFragmentManager().findFragmentByTag("f1");
        return fragment instanceof PluginsStore ? (PluginsStore) fragment : pluginsStore;
    }

    private InstalledPlugins activeInstalledPlugins() {
        Fragment fragment = getSupportFragmentManager().findFragmentByTag("f0");
        return fragment instanceof InstalledPlugins ? (InstalledPlugins) fragment : installedPlugins;
    }

    public PluginsManager getPluginsManager() {
        if (pluginsManager == null) {
            Utils utils = new Utils(this);
            pluginsManager = new PluginsManager(this, this, utils);
        }
        return pluginsManager;
    }

    public class ViewPagerFragmentStateAdapter extends FragmentStateAdapter {

        public ViewPagerFragmentStateAdapter(@NonNull FragmentActivity fragmentActivity) {
            super(fragmentActivity);
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            switch (position) {
                case 0:
                    return installedPlugins;
                case 1:
                    return pluginsStore;
            }
            return installedPlugins;
        }

        @Override
        public int getItemCount() {
            return titles.length;
        }
    }

    void showLoading(String msg, Utils utils) {
        if(progress != null && progress.isShowing()) {
            return;
        }
        progress = new ProgressDialog(PluginsActivity.this);
        try {
            progress.setTitle(utils.getSpannableFont(getResources().getString(R.string.app_name)));
            progress.setMessage(utils.getSpannableFont(msg));
            progress.setProgressStyle(ProgressDialog.STYLE_SPINNER);
            progress.setIndeterminate(true);
            progress.setProgress(0);
            progress.setCancelable(false);
            progress.setCanceledOnTouchOutside(false);
            progress.show();
        } catch (Exception e) {
            Log.d(Constants.LOG_TAG, e.toString());
        }
    }

    void hideLoading() {
        if(progress != null && progress.isShowing()) {
            progress.cancel();
        }
    }
}
