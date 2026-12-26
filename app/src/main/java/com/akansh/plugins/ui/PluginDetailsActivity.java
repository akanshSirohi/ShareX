package com.akansh.plugins.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Spanned;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.akansh.plugins.PluginPresentation;
import com.akansh.plugins.PluginsDBHelper;
import com.akansh.plugins.PluginsManager;
import com.akansh.plugins.common.Plugin;
import com.akansh.sharex.R;
import com.akansh.sharex.common.EdgeToEdge;
import com.akansh.sharex.common.Utils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.Markwon;
import io.noties.markwon.MarkwonConfiguration;
import io.noties.markwon.image.ImageItem;
import io.noties.markwon.image.ImagesPlugin;
import io.noties.markwon.image.SchemeHandler;
import io.noties.markwon.image.destination.ImageDestinationProcessor;

public class PluginDetailsActivity extends AppCompatActivity {
    private static final String GALLERY_SCHEME = "sharex-gallery";
    private final ExecutorService assets = Executors.newFixedThreadPool(3);
    private TextView body;

    static Intent intent(PluginsActivity activity, Plugin plugin, boolean fromStore) {
        return new Intent(activity, PluginDetailsActivity.class)
                .putExtra("package", plugin.getPlugin_package_name())
                .putExtra("name", plugin.getPlugin_name())
                .putExtra("description", plugin.getPlugin_description())
                .putExtra("author", plugin.getPlugin_author())
                .putExtra("version", plugin.getPlugin_version())
                .putExtra("uid", plugin.getPlugin_uid())
                .putExtra("store", fromStore);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent intent = getIntent();
        String packageName = intent.getStringExtra("package");
        if (!PluginPresentation.validPackage(packageName)) {
            finish();
            return;
        }
        setContentView(R.layout.activity_plugin_details);
        EdgeToEdge.apply(this, findViewById(R.id.plugin_detail_root));
        findViewById(R.id.plugin_detail_back).setOnClickListener(view -> finish());
        android.widget.TextView name = findViewById(R.id.plugin_detail_name);
        name.setText(intent.getStringExtra("name"));
        android.widget.TextView byline = findViewById(R.id.plugin_detail_byline);
        byline.setText(getString(R.string.plugin_details_byline, intent.getStringExtra("author"), intent.getStringExtra("version")));

        PluginsManager manager = new PluginsManager(this, this, new Utils(this));
        String uid = intent.getStringExtra("uid");
        File local = PluginPresentation.installedFolder(this, uid);
        PluginPresentation presentation = new PluginPresentation(this, packageName, local);
        presentation.loadIcon(findViewById(R.id.plugin_detail_icon));

        MaterialButton install = findViewById(R.id.plugin_detail_install);
        if (intent.getBooleanExtra("store", false)) {
            try (PluginsDBHelper db = new PluginsDBHelper(this)) {
                if (db.getInstalledPluginsPackages().contains(packageName)) markInstalled(install);
            }
            install.setOnClickListener(view -> {
                install.setEnabled(false);
                install.setText(R.string.plugin_zip_installing);
                manager.downloadPlugin(packageName);
            });
            manager.setPluginsManagerPluginStatusListener(result -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                if (result.error) {
                    install.setText(R.string.plugin_details_install);
                    install.setEnabled(true);
                } else {
                    markInstalled(install);
                    setResult(RESULT_OK);
                }
            });
        } else {
            install.setVisibility(View.GONE);
        }

        TextView summary = findViewById(R.id.plugin_detail_summary);
        summary.setText(intent.getStringExtra("description"));
        body = findViewById(R.id.plugin_detail_body);
        Markwon markwon = createMarkdownRenderer(presentation);
        View loadingIndicator = findViewById(R.id.plugin_detail_loading);

        assets.execute(() -> {
            Spanned description = null;
            try {
                String markdown = presentation.markdown();
                if (markdown != null && !markdown.trim().isEmpty()) description = markwon.toMarkdown(markdown);
            } catch (Exception error) {
                android.util.Log.w("ShareX", "Plugin description unavailable for " + packageName, error);
            }
            Spanned rendered = description;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                loadingIndicator.setVisibility(View.GONE);
                if (rendered != null) {
                    findViewById(R.id.plugin_detail_about).setVisibility(View.VISIBLE);
                    body.setVisibility(View.VISIBLE);
                    markwon.setParsedMarkdown(body, rendered);
                }
            });
        });
        assets.execute(() -> {
            try {
                List<String> gallery = presentation.gallery();
                if (gallery.isEmpty()) return;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    RecyclerView list = findViewById(R.id.plugin_detail_gallery);
                    list.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
                    list.setAdapter(new GalleryAdapter(presentation, gallery));
                    findViewById(R.id.plugin_detail_gallery_section).setVisibility(View.VISIBLE);
                });
            } catch (Exception error) {
                android.util.Log.w("ShareX", "Plugin gallery unavailable for " + packageName, error);
            }
        });
    }

    private static void markInstalled(MaterialButton install) {
        install.setText(R.string.plugin_details_installed);
        install.setEnabled(false);
    }

    static String galleryPath(String destination) {
        Uri uri = Uri.parse(destination);
        if (uri.getScheme() != null || uri.getAuthority() != null || uri.getQuery() != null) return null;
        String path = uri.getPath();
        if (path != null && path.startsWith("./")) path = path.substring(2);
        return PluginPresentation.galleryImage(path) ? path : null;
    }

    private Markwon createMarkdownRenderer(PluginPresentation presentation) {
        return Markwon.builder(this)
                .usePlugin(ImagesPlugin.create().executorService(assets).addSchemeHandler(new SchemeHandler() {
                    @Override public Collection<String> supportedSchemes() {
                        return Collections.singleton(GALLERY_SCHEME);
                    }
                    @Override public ImageItem handle(@NonNull String raw, @NonNull Uri uri) {
                        String path = uri.getPath();
                        if (path != null && path.startsWith("/")) {
                            try {
                                Bitmap bitmap = presentation.galleryBitmap(path.substring(1), 1200);
                                if (bitmap != null) return ImageItem.withResult(new BitmapDrawable(getResources(), bitmap));
                            } catch (Exception error) {
                                android.util.Log.w("ShareX", "Plugin description image unavailable", error);
                            }
                        }
                        return ImageItem.withResult(new android.graphics.drawable.ColorDrawable());
                    }
                }))
                .usePlugin(new AbstractMarkwonPlugin() {
                    @Override public void configureConfiguration(@NonNull MarkwonConfiguration.Builder builder) {
                        builder.imageDestinationProcessor(new ImageDestinationProcessor() {
                            @NonNull @Override public String process(@NonNull String destination) {
                                String path = galleryPath(destination);
                                return path == null ? GALLERY_SCHEME + ":///" : GALLERY_SCHEME + ":///" + Uri.encode(path, "/");
                            }
                        });
                        builder.linkResolver((view, destination) -> {
                            Uri uri = Uri.parse(destination);
                            if (!"https".equals(uri.getScheme()) || uri.getHost() == null) return;
                            try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                            catch (android.content.ActivityNotFoundException ignored) { }
                        });
                    }
                }).build();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class GalleryAdapter extends RecyclerView.Adapter<GalleryCard> {
        private final PluginPresentation presentation;
        private final List<String> paths;

        GalleryAdapter(PluginPresentation presentation, List<String> paths) {
            this.presentation = presentation;
            this.paths = paths;
        }

        @NonNull @Override public GalleryCard onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            MaterialCardView card = new MaterialCardView(parent.getContext());
            card.setRadius(dp(14));
            card.setStrokeColor(getColor(R.color.outline_soft));
            card.setStrokeWidth(dp(1));
            card.setCardElevation(0);
            card.setCardBackgroundColor(getColor(R.color.surface_container));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(dp(180), ViewGroup.LayoutParams.MATCH_PARENT);
            params.setMarginEnd(dp(10));
            card.setLayoutParams(params);
            ImageView image = new ImageView(parent.getContext());
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(image, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return new GalleryCard(card, image);
        }

        @Override public void onBindViewHolder(@NonNull GalleryCard holder, int position) {
            holder.clear();
            String path = paths.get(position);
            holder.path = path;
            String name = path.substring(path.lastIndexOf('/') + 1);
            holder.itemView.setContentDescription(name);
            holder.pending = assets.submit(() -> {
                try {
                    Bitmap bitmap = presentation.galleryBitmap(path, 1200);
                    if (bitmap == null) return;
                    runOnUiThread(() -> {
                        if (isDestroyed() || !path.equals(holder.path)) return;
                        int width = Math.max(dp(100), Math.min(dp(300),
                                Math.round(dp(224) * (float) bitmap.getWidth() / bitmap.getHeight())));
                        if (holder.itemView.getLayoutParams().width != width) {
                            ViewGroup.LayoutParams params = holder.itemView.getLayoutParams();
                            params.width = width;
                            holder.itemView.setLayoutParams(params);
                        }
                        holder.image.setImageBitmap(bitmap);
                        holder.itemView.setOnClickListener(view -> {
                            int selected = holder.getBindingAdapterPosition();
                            if (selected == RecyclerView.NO_POSITION) return;
                            startActivity(new Intent(PluginDetailsActivity.this, ScreenshotActivity.class)
                                    .putExtra("package", getIntent().getStringExtra("package"))
                                    .putExtra("uid", getIntent().getStringExtra("uid"))
                                    .putStringArrayListExtra("paths", new java.util.ArrayList<>(paths))
                                    .putExtra("selected", selected));
                        });
                    });
                } catch (Exception error) {
                    if (!Thread.currentThread().isInterrupted()) {
                        android.util.Log.w("ShareX", "Plugin screenshot unavailable", error);
                    }
                }
            });
        }

        @Override public void onViewRecycled(@NonNull GalleryCard holder) { holder.clear(); }
        @Override public int getItemCount() { return paths.size(); }
    }

    private static final class GalleryCard extends RecyclerView.ViewHolder {
        final ImageView image;
        String path;
        Future<?> pending;

        GalleryCard(View card, ImageView image) {
            super(card);
            this.image = image;
        }

        void clear() {
            if (pending != null) pending.cancel(true);
            path = null;
            image.setImageDrawable(null);
            itemView.setOnClickListener(null);
        }
    }

    @Override protected void onDestroy() {
        assets.shutdownNow();
        super.onDestroy();
    }
}
