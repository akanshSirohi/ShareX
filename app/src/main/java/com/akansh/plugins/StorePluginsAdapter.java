package com.akansh.plugins;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;


import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.akansh.sharex.R;
import com.akansh.plugins.common.Plugin;

import java.util.ArrayList;

public class StorePluginsAdapter extends RecyclerView.Adapter<StorePluginsAdapter.ItemViewHolder> {

    Context ctx;
    ArrayList<Plugin> pluginArrayList;
    StorePluginsActionListener storePluginsActionListener;

    public StorePluginsAdapter(Context ctx, ArrayList<Plugin> pluginArrayList) {
        this.ctx = ctx;
        this.pluginArrayList = pluginArrayList;
    }

    @NonNull
    @Override
    public ItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        // The RecyclerView carries the Activity's Material theme, unlike an application context.
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.store_list_item, parent, false);
        return new StorePluginsAdapter.ItemViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ItemViewHolder holder, int position) {
        Plugin plugin = this.pluginArrayList.get(position);
        holder.plugin_title.setText(plugin.getPlugin_name());
        holder.plugin_author.setText(plugin.getPlugin_author());
        holder.plugin_version.setText(plugin.getPlugin_version());
        holder.plugin_description.setText(plugin.getPlugin_description());

        holder.plugin_description.setEllipsize(TextUtils.TruncateAt.END);
        holder.plugin_description.setMaxLines(3);

        new PluginPresentation(ctx, plugin.getPlugin_package_name(), null)
                .loadIcon(holder.itemView.findViewById(R.id.imageView));
    }

    public void updateStorePluginsList(ArrayList<Plugin> updatedPluginsList) {
        this.pluginArrayList = updatedPluginsList;
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return pluginArrayList.size();
    }

    public class ItemViewHolder extends RecyclerView.ViewHolder {

        public TextView plugin_title, plugin_version, plugin_author, plugin_description;

        public ItemViewHolder(@NonNull View itemView) {
            super(itemView);
            plugin_title = itemView.findViewById(R.id.store_title);
            plugin_version = itemView.findViewById(R.id.store_version);
            plugin_author = itemView.findViewById(R.id.store_author);
            plugin_description = itemView.findViewById(R.id.store_description);

            itemView.setOnClickListener(view -> {
                int position = getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION && storePluginsActionListener != null) {
                    storePluginsActionListener.onOpenPlugin(pluginArrayList.get(position));
                }
            });
        }
    }

    public void setStorePluginsActionListener(StorePluginsActionListener storePluginsActionListener) {
        this.storePluginsActionListener = storePluginsActionListener;
    }

    public interface StorePluginsActionListener {
        void onOpenPlugin(Plugin plugin);
    }

}
