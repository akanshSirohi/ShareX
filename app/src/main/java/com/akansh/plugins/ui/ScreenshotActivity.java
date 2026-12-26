package com.akansh.plugins.ui;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.akansh.plugins.PluginPresentation;
import com.akansh.sharex.R;
import com.akansh.sharex.common.EdgeToEdge;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class ScreenshotActivity extends AppCompatActivity {
    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    private PluginPresentation presentation;
    private List<String> paths;
    private ViewPager2 pager;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        paths = getIntent().getStringArrayListExtra("paths");
        String packageName = getIntent().getStringExtra("package");
        if (paths == null || paths.isEmpty() || !PluginPresentation.validPackage(packageName)) {
            finish();
            return;
        }
        presentation = new PluginPresentation(this, packageName,
                PluginPresentation.installedFolder(this, getIntent().getStringExtra("uid")));
        setContentView(R.layout.activity_plugin_screenshots);
        View root = findViewById(R.id.screenshot_root);
        EdgeToEdge.apply(this, root);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), root);
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
        findViewById(R.id.screenshot_close).setOnClickListener(view -> finish());
        TextView position = findViewById(R.id.screenshot_position);
        pager = findViewById(R.id.screenshot_pages);
        pager.setAdapter(new Pages());
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int index) {
                position.setText(getString(R.string.plugin_screenshot_position, index + 1, paths.size()));
            }
        });
        int selected = state == null ? getIntent().getIntExtra("selected", 0) : state.getInt("selected");
        pager.setCurrentItem(selected, false);
        position.setText(getString(R.string.plugin_screenshot_position, pager.getCurrentItem() + 1, paths.size()));
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        if (pager != null) state.putInt("selected", pager.getCurrentItem());
    }

    @Override protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }

    private final class Pages extends RecyclerView.Adapter<Page> {
        @NonNull @Override public Page onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FrameLayout frame = new FrameLayout(parent.getContext());
            frame.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, MATCH_PARENT));
            return new Page(frame);
        }

        @Override public void onBindViewHolder(@NonNull Page page, int index) {
            page.load(paths.get(index));
        }

        @Override public void onViewDetachedFromWindow(@NonNull Page page) {
            page.image.resetZoom();
        }

        @Override public void onViewRecycled(@NonNull Page page) { page.clear(); }
        @Override public int getItemCount() { return paths.size(); }
    }

    private final class Page extends RecyclerView.ViewHolder {
        final ScreenshotImage image = new ScreenshotImage(ScreenshotActivity.this);
        final ProgressBar progress = new ProgressBar(ScreenshotActivity.this);
        final TextView error = new TextView(ScreenshotActivity.this);
        Future<?> task;
        String path;

        Page(FrameLayout frame) {
            super(frame);
            frame.addView(image, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
            frame.addView(progress, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
            error.setText(R.string.plugin_screenshot_error);
            error.setTextColor(Color.WHITE);
            error.setOnClickListener(view -> load(path));
            frame.addView(error, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        }

        void clear() {
            if (task != null) task.cancel(true);
            path = null;
            image.setImageDrawable(null);
        }

        void load(String filename) {
            clear();
            path = filename;
            image.setContentDescription(filename.substring(filename.lastIndexOf('/') + 1));
            progress.setVisibility(View.VISIBLE);
            error.setVisibility(View.GONE);
            task = loader.submit(() -> {
                Bitmap bitmap;
                try {
                    bitmap = presentation.galleryBitmap(filename, 2560);
                } catch (Exception unavailable) {
                    bitmap = null;
                }
                Bitmap result = bitmap;
                runOnUiThread(() -> {
                    if (isDestroyed() || !filename.equals(path)) return;
                    progress.setVisibility(View.GONE);
                    if (result == null) error.setVisibility(View.VISIBLE);
                    else image.display(result);
                });
            });
        }
    }
}
