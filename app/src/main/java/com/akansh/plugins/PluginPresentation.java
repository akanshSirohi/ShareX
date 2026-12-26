package com.akansh.plugins;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.util.LruCache;
import android.widget.ImageView;

import com.akansh.sharex.R;
import com.caverock.androidsvg.SVG;

import org.json.JSONArray;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import okhttp3.Cache;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Optional store assets, addressed relative to the plugin's repository or installed folder. */
public final class PluginPresentation {
    public static final String GALLERY = "sharex_store_gallery";
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_TEXT_BYTES = 256 * 1024;
    private static final String[] ICONS = {"app_icon.svg", "app_icon.png", "app_icon.jpg"};
    private static final ExecutorService ICON_WORK = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> ICON_CACHE = new LruCache<>(64);
    private static OkHttpClient client;

    private final String packageName;
    private final File local;
    private final OkHttpClient http;

    public PluginPresentation(android.content.Context context, String packageName, File local) {
        this.packageName = packageName;
        this.local = local;
        synchronized (PluginPresentation.class) {
            if (client == null) {
                client = new OkHttpClient.Builder()
                        .cache(new Cache(new File(context.getCacheDir(), "plugin-store-http"), 24L * 1024 * 1024))
                        .callTimeout(10, TimeUnit.SECONDS).build();
            }
            http = client;
        }
    }

    public static boolean validPackage(String value) {
        return value != null && value.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*");
    }

    public static File installedFolder(android.content.Context context, String uid) {
        return uid != null && uid.matches("[A-Za-z0-9_-]+")
                ? new File(new File(context.getDataDir(), "plugins"), uid) : null;
    }

    public static String imageMime(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        return null;
    }

    public static boolean galleryImage(String path) {
        if (path == null || !path.startsWith(GALLERY + "/") || imageMime(path) == null) return false;
        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")
                    || segment.indexOf('\\') >= 0 || segment.codePoints().anyMatch(Character::isISOControl)) return false;
        }
        return true;
    }

    public byte[] galleryImageBytes(String path) throws IOException {
        return galleryImage(path) ? asset(path, MAX_IMAGE_BYTES) : null;
    }

    public Bitmap galleryBitmap(String path, int maxDimension) throws Exception {
        byte[] bytes = galleryImageBytes(path);
        return bytes == null ? null : decodeImage(bytes, path, maxDimension);
    }

    public String markdown() throws IOException {
        byte[] bytes = asset("readme.md", MAX_TEXT_BYTES);
        if (bytes == null) bytes = asset("README.md", MAX_TEXT_BYTES);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    public List<String> gallery() throws IOException {
        List<String> paths = new ArrayList<>();
        if (local != null) {
            File[] files = new File(local, GALLERY).listFiles();
            if (files != null) {
                for (File file : files) if (file.isFile()) addImage(paths, file.getName());
                Collections.sort(paths);
                return paths;
            }
        }
        byte[] listing = remote(GALLERY, MAX_TEXT_BYTES, "application/vnd.github+json");
        if (listing == null) return paths;
        try {
            JSONArray entries = new JSONArray(new String(listing, StandardCharsets.UTF_8));
            for (int i = 0; i < entries.length() && paths.size() < 40; i++) {
                org.json.JSONObject entry = entries.getJSONObject(i);
                if ("file".equals(entry.optString("type"))) addImage(paths, entry.getString("name"));
            }
        } catch (org.json.JSONException error) {
            throw new IOException("Invalid gallery listing", error);
        }
        return paths;
    }

    private static void addImage(List<String> paths, String filename) {
        String path = GALLERY + "/" + filename;
        if (paths.size() < 40 && filename.indexOf('/') < 0 && galleryImage(path)) paths.add(path);
    }

    public void loadIcon(ImageView view) {
        int inset = Math.round(8 * view.getResources().getDisplayMetrics().density);
        view.setPadding(inset, inset, inset, inset);
        view.setImageResource(R.drawable.ic_plugin);
        Object binding = new Object();
        view.setTag(binding);
        String key = packageName + "|" + (local == null ? "store" : local.getPath() + local.lastModified());
        Bitmap cached = ICON_CACHE.get(key);
        if (cached != null) {
            showIcon(view, cached);
            return;
        }
        java.lang.ref.WeakReference<ImageView> target = new java.lang.ref.WeakReference<>(view);
        ICON_WORK.execute(() -> {
            Bitmap icon = ICON_CACHE.get(key);
            if (icon == null) icon = readIcon();
            if (icon == null) return;
            ICON_CACHE.put(key, icon);
            Bitmap result = icon;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                ImageView current = target.get();
                if (current != null && current.getTag() == binding) showIcon(current, result);
            });
        });
    }

    private static void showIcon(ImageView view, Bitmap bitmap) {
        view.setPadding(0, 0, 0, 0);
        view.setImageBitmap(bitmap);
    }

    private Bitmap readIcon() {
        for (String name : ICONS) {
            try {
                byte[] bytes = asset(name, 1024 * 1024);
                if (bytes == null) continue;
                Bitmap icon = decodeImage(bytes, name, 256);
                if (icon != null) return icon;
            } catch (Exception ignored) {
                // Try the next format or retain the default icon.
            }
        }
        return null;
    }

    private static Bitmap decodeImage(byte[] bytes, String path, int maxDimension) throws Exception {
        if ("image/svg+xml".equals(imageMime(path))) {
            String xml = new String(bytes, StandardCharsets.UTF_8);
            if (xml.indexOf('\0') >= 0 || xml.contains("<!DOCTYPE")) return null;
            SVG svg = SVG.getFromString(xml);
            float ratio = svg.getDocumentAspectRatio();
            if (!Float.isFinite(ratio) || ratio <= 0) ratio = 1;
            int width = Math.max(1, Math.round(maxDimension * Math.min(ratio, 1f)));
            int height = Math.max(1, Math.round(maxDimension * Math.min(1f / ratio, 1f)));
            if (svg.getDocumentViewBox() == null && svg.getDocumentWidth() > 0 && svg.getDocumentHeight() > 0) {
                svg.setDocumentViewBox(0, 0, svg.getDocumentWidth(), svg.getDocumentHeight());
            }
            svg.setDocumentWidth(width);
            svg.setDocumentHeight(height);
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            svg.renderToCanvas(new Canvas(bitmap), new RectF(0, 0, width, height));
            return bitmap;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > maxDimension) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private byte[] asset(String path, int limit) throws IOException {
        if (local != null) {
            File file = new File(local, path).getCanonicalFile();
            if (file.getPath().startsWith(local.getCanonicalPath() + File.separator) && file.isFile()) {
                try (InputStream input = new FileInputStream(file)) { return bounded(input, limit); }
            }
        }
        try {
            byte[] bytes = remote(path, limit, null);
            if (bytes != null) return bytes;
        } catch (IOException rawError) {
            try {
                return remote(path, limit, "application/vnd.github.v3.raw");
            } catch (IOException apiError) {
                rawError.addSuppressed(apiError);
                throw rawError;
            }
        }
        return remote(path, limit, "application/vnd.github.v3.raw");
    }

    private byte[] remote(String path, int limit, String accept) throws IOException {
        if (!validPackage(packageName)) return null;
        HttpUrl.Builder url = new HttpUrl.Builder().scheme("https");
        if (accept == null) {
            url.host("raw.githubusercontent.com").addPathSegments("akanshSirohi/ShareX-Plugins/HEAD");
        } else {
            url.host("api.github.com").addPathSegments("repos/akanshSirohi/ShareX-Plugins/contents");
        }
        url.addPathSegment(packageName);
        for (String segment : path.split("/")) url.addPathSegment(segment);
        Request.Builder request = new Request.Builder().url(url.build());
        if (accept != null) request.header("Accept", accept);
        try (Response response = http.newCall(request.build()).execute()) {
            if (response.code() == 404) return null;
            okhttp3.ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) throw new IOException("Plugin assets HTTP " + response.code());
            if (body.contentLength() > limit) throw new IOException("Plugin asset is too large");
            return bounded(body.byteStream(), limit);
        }
    }

    private static byte[] bounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int size;
        while ((size = input.read(buffer)) != -1) {
            if (size > limit - output.size()) throw new IOException("Plugin asset is too large");
            output.write(buffer, 0, size);
        }
        return output.toByteArray();
    }
}
