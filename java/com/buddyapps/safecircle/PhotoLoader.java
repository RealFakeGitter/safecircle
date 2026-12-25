package com.buddyapps.safecircle;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small thumbnail loader for official registry photos (imageUri from the NSOPW response).
 * Uses an in-memory LRU cache, an on-disk cache in the app's cache folder, and a few worker
 * threads. Photos are loaded straight from the reporting registry; no third-party image proxy.
 */
final class PhotoLoader {
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final long DISK_LIMIT = 40L * 1024L * 1024L;
    private static final long DISK_TRIM_TO = 28L * 1024L * 1024L;
    private static PhotoLoader instance;

    private final Context app;
    private final LruCache<String, Bitmap> memory;
    private final Set<String> inFlight = new HashSet<>();
    private final Set<String> failed = new HashSet<>();
    private final Object lock = new Object();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final File dir;
    private volatile boolean trimmed;

    static synchronized PhotoLoader get(Context c) {
        if (instance == null) instance = new PhotoLoader(c.getApplicationContext());
        return instance;
    }

    private PhotoLoader(Context app) {
        this.app = app;
        int maxKb = 18 * 1024;
        memory = new LruCache<String, Bitmap>(maxKb) {
            @Override protected int sizeOf(String key, Bitmap value) {
                return Math.max(1, value.getByteCount() / 1024);
            }
        };
        dir = new File(app.getCacheDir(), "registry_photos");
    }

    /** Turns a registry image URL into one we can load safely, or an empty string. */
    static String normalizeUrl(String raw) {
        if (raw == null) return "";
        String u = raw.trim();
        if (u.isEmpty()) return "";
        if (u.regionMatches(true, 0, "http://", 0, 7)) u = "https://" + u.substring(7);
        if (!u.regionMatches(true, 0, "https://", 0, 8)) return "";
        return u;
    }

    interface ThumbCallback {
        void onThumb(Bitmap bmp);
    }

    /**
     * Loads a cached photo for a map popup thumbnail, or null when there is none.
     * The callback always runs on the main thread. Does not recycle the returned bitmap.
     */
    void loadThumb(String rawUrl, final ThumbCallback cb) {
        final String url = normalizeUrl(rawUrl);
        if (url.isEmpty()) {
            main.post(() -> cb.onThumb(null));
            return;
        }
        Bitmap cached = memory.get(url);
        if (cached != null && !cached.isRecycled()) {
            main.post(() -> cb.onThumb(cached));
            return;
        }
        synchronized (lock) {
            if (failed.contains(url)) {
                main.post(() -> cb.onThumb(null));
                return;
            }
        }
        pool.execute(() -> {
            Bitmap bmp = null;
            try {
                byte[] data = readDisk(url);
                if (data != null) bmp = decode(data, 384);
                if (bmp == null) {
                    data = download(url);
                    if (data != null) {
                        bmp = decode(data, 384);
                        if (bmp != null) writeDisk(url, data);
                    }
                }
            } catch (Throwable ignored) {}
            final Bitmap result = bmp;
            if (result != null) {
                memory.put(url, result);
            } else {
                synchronized (lock) { failed.add(url); }
            }
            main.post(() -> cb.onThumb(result));
        });
    }

    /** Shows the photo for url in the view, or a neutral placeholder when there is none. */
    void bind(final ImageView view, String rawUrl, int radiusDp) {
        if (view == null) return;
        final String url = normalizeUrl(rawUrl);
        final int radius = radiusDp;
        view.setTag(url);
        showPlaceholder(view, radius);
        if (url.isEmpty()) return;

        Bitmap cached = memory.get(url);
        if (cached != null && !cached.isRecycled()) {
            showBitmap(view, cached, radius);
            return;
        }
        synchronized (lock) {
            if (failed.contains(url) || inFlight.contains(url)) return;
            inFlight.add(url);
        }
        pool.execute(() -> {
            Bitmap bmp = null;
            try {
                byte[] data = readDisk(url);
                if (data != null) bmp = decode(data, 384);
                if (bmp == null) {
                    data = download(url);
                    if (data != null) {
                        bmp = decode(data, 384);
                        if (bmp != null) writeDisk(url, data);
                    }
                }
            } catch (Throwable ignored) {}
            final Bitmap result = bmp;
            if (result != null) memory.put(url, result);
            main.post(() -> {
                synchronized (lock) {
                    inFlight.remove(url);
                    if (result == null) failed.add(url);
                }
                if (result != null && url.equals(view.getTag()) && !result.isRecycled()) {
                    showBitmap(view, result, radius);
                }
            });
        });
    }

    private void showPlaceholder(ImageView view, int radiusDp) {
        view.setClipToOutline(true);
        view.setBackground(Ui.roundStroke(app, Color.parseColor("#1A2740"), Ui.LINE, radiusDp, 1));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setColorFilter(Ui.HINT);
        view.setImageResource(R.drawable.ic_person);
    }

    private void showBitmap(ImageView view, Bitmap bmp, int radiusDp) {
        view.setClipToOutline(true);
        view.setBackground(Ui.round(app, Color.parseColor("#1A2740"), radiusDp));
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.clearColorFilter();
        view.setImageBitmap(bmp);
    }

    private byte[] download(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(18000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
            conn.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
            int code = conn.getResponseCode();
            if (code != 200) return null;
            int len = conn.getContentLength();
            if (len > MAX_BYTES) return null;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream(len > 0 ? Math.min(len, 256 * 1024) : 32 * 1024);
            byte[] buf = new byte[16 * 1024];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) break;
                out.write(buf, 0, n);
            }
            in.close();
            return out.toByteArray();
        } catch (Throwable e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private Bitmap decode(byte[] data, int maxDimension) {
        if (data == null || data.length < 64) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            int biggest = Math.max(bounds.outWidth, bounds.outHeight);
            while (biggest / sample > maxDimension) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        } catch (Throwable e) {
            return null;
        }
    }

    private File fileFor(String url) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xff));
            return new File(dir, sb.toString() + ".img");
        } catch (Exception e) {
            return new File(dir, Integer.toHexString(url.hashCode()) + ".img");
        }
    }

    private byte[] readDisk(String url) {
        try {
            File f = fileFor(url);
            if (!f.isFile() || f.length() < 64 || f.length() > MAX_BYTES) return null;
            byte[] data = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int off = 0;
                while (off < data.length) {
                    int n = in.read(data, off, data.length - off);
                    if (n < 0) break;
                    off += n;
                }
                if (off != data.length) return null;
            } finally {
                in.close();
            }
            // Touch for LRU trimming.
            f.setLastModified(System.currentTimeMillis());
            return data;
        } catch (Throwable e) {
            return null;
        }
    }

    private void writeDisk(String url, byte[] data) {
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            File target = fileFor(url);
            if (target.isFile()) return;
            File tmp = new File(dir, target.getName() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try { out.write(data); } finally { out.close(); }
            if (!tmp.renameTo(target)) tmp.delete();
            if (!trimmed) {
                trimmed = true;
                trimDisk();
            }
        } catch (Throwable ignored) {}
    }

    private void trimDisk() {
        try {
            File[] files = dir.listFiles();
            if (files == null) return;
            long total = 0;
            List<File> imgs = new ArrayList<>();
            for (File f : files) {
                if (f.isFile() && f.getName().endsWith(".img")) {
                    total += f.length();
                    imgs.add(f);
                }
            }
            if (total <= DISK_LIMIT) return;
            File[] arr = imgs.toArray(new File[0]);
            Arrays.sort(arr, new Comparator<File>() {
                @Override public int compare(File a, File b) {
                    return Long.compare(a.lastModified(), b.lastModified());
                }
            });
            for (File f : arr) {
                if (total <= DISK_TRIM_TO) break;
                long len = f.length();
                if (f.delete()) total -= len;
            }
        } catch (Throwable ignored) {}
    }
}
