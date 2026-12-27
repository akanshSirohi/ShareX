package com.akansh.plugins;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;

import com.akansh.plugins.common.Plugin;
import com.akansh.sharex.R;

import java.util.ArrayList;
import java.util.HashMap;

public class InstalledPluginsAdapter extends RecyclerView.Adapter<InstalledPluginsAdapter.ItemViewHolder> {
    private final Context context;
    private ArrayList<Plugin> plugins;
    private HashMap<String, Integer> catalogVersions = new HashMap<>();
    private InstalledPluginsActionListener listener;

    public InstalledPluginsAdapter(Context context, ArrayList<Plugin> plugins) {
        this.context = context;
        this.plugins = plugins;
    }

    public void setApps_config(HashMap<String, Integer> catalogVersions) {
        this.catalogVersions = catalogVersions;
    }

    static class ItemViewHolder extends RecyclerView.ViewHolder {
        final TextView title, metadata, description;
        final ImageView icon;
        final View more, browser;

        ItemViewHolder(@NonNull View view) {
            super(view);
            title = view.findViewById(R.id.plugin_title);
            metadata = view.findViewById(R.id.plugin_author);
            description = view.findViewById(R.id.plugin_description);
            icon = view.findViewById(R.id.imageView);
            more = view.findViewById(R.id.plugin_more);
            browser = view.findViewById(R.id.plugin_external_link);
        }
    }

    @NonNull
    @Override
    public ItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ItemViewHolder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.plugin_list_item, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ItemViewHolder holder, int position) {
        Plugin plugin = plugins.get(position);
        holder.title.setText(plugin.getPlugin_name());
        holder.metadata.setText(context.getString(R.string.plugin_card_metadata,
                plugin.getPlugin_author(), plugin.getPlugin_version()));
        holder.description.setText(plugin.getPlugin_description());
        holder.description.setEllipsize(TextUtils.TruncateAt.END);
        holder.description.setMaxLines(3);
        new PluginPresentation(context, plugin.getPlugin_package_name(),
                PluginPresentation.installedFolder(context, plugin.getPlugin_uid())).loadIcon(holder.icon);
        holder.itemView.setOnClickListener(view -> listener.onOpenPlugin(plugin));
        holder.browser.setEnabled(plugin.isPlugin_enabled());
        holder.browser.setAlpha(plugin.isPlugin_enabled() ? 1f : 0.38f);
        holder.browser.setOnClickListener(view -> listener.onPluginExternalLinkClick(plugin.getPlugin_uid()));
        holder.more.setOnClickListener(view -> showOptions(view, plugin));
    }

    private void showOptions(View anchor, Plugin plugin) {
        PopupMenu menu = new PopupMenu(anchor.getContext(), anchor);
        menu.getMenu().add(R.string.plugin_enabled_label).setCheckable(true)
                .setChecked(plugin.isPlugin_enabled()).setOnMenuItemClickListener(item -> {
                    if (listener.onPluginStatusChange(plugin, !plugin.isPlugin_enabled())) {
                        notifyDataSetChanged();
                    }
                    return true;
                });
        menu.getMenu().add(R.string.plugin_card_info).setOnMenuItemClickListener(item -> {
            listener.onPluginInfo(plugin);
            return true;
        });
        menu.getMenu().add(R.string.plugin_require_permission).setCheckable(true)
                .setChecked(plugin.isPermissionRequired()).setOnMenuItemClickListener(item -> {
                    listener.onPluginPermissionChange(plugin, !plugin.isPermissionRequired());
                    return true;
                });
        Integer catalogVersion = catalogVersions.get(plugin.getPlugin_package_name());
        if (catalogVersion != null && catalogVersion != plugin.getPlugin_version_code()) {
            menu.getMenu().add(R.string.plugin_update_action).setOnMenuItemClickListener(item -> {
                listener.onUpdatePlugin(plugin);
                return true;
            });
        }
        menu.getMenu().add(R.string.plugin_uninstall_action).setOnMenuItemClickListener(item -> {
            listener.onUninstallPlugin(plugin);
            return true;
        });
        menu.show();
    }

    public void updateInstalledPluginsList(ArrayList<Plugin> plugins) {
        this.plugins = plugins;
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return plugins.size();
    }

    public void setListener(InstalledPluginsActionListener listener) {
        this.listener = listener;
    }

    public interface InstalledPluginsActionListener {
        void onOpenPlugin(Plugin plugin);
        void onPluginInfo(Plugin plugin);
        void onUninstallPlugin(Plugin plugin);
        void onUpdatePlugin(Plugin plugin);
        boolean onPluginStatusChange(Plugin plugin, boolean enabled);
        void onPluginPermissionChange(Plugin plugin, boolean required);
        void onPluginExternalLinkClick(String uid);
    }
}
