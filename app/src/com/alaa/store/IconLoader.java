package com.alaa.store;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * App-icon loading: background download, memory cache (LruCache) + disk cache
 * (internal storage), downsampled decode. While loading or on failure the
 * caller's placeholder (gold initial-letter tile) stays visible.
 */
public final class IconLoader {

    private static final int MAX_ICON_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ICON_PX = 512;

    private final Context appContext;
    private final ExecutorService executor;
    private final Handler mainHandler;
    private final LruCache<String, Bitmap> memoryCache;

    public IconLoader(Context context) {
        this.appContext = context.getApplicationContext();
        this.executor = Executors.newFixedThreadPool(4);
        this.mainHandler = new Handler(Looper.getMainLooper());
        // ~8 MB of decoded icons is plenty for a TV catalog grid.
        this.memoryCache = new LruCache<String, Bitmap>(8 * 1024) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return bitmap.getByteCount() / 1024;
            }
        };
    }

    /**
     * Loads {@code url} into {@code imageView}. {@code placeholder} is shown
     * until the bitmap arrives and stays if loading fails. Safe to call for
     * recycled/rebuilt views: a tag check drops stale results.
     */
    public void load(final String url, final ImageView imageView, final View placeholder) {
        if (url == null || url.length() == 0) {
            imageView.setVisibility(View.INVISIBLE);
            placeholder.setVisibility(View.VISIBLE);
            return;
        }
        imageView.setTag(url);
        Bitmap cached = memoryCache.get(url);
        if (cached != null) {
            imageView.setImageBitmap(cached);
            imageView.setVisibility(View.VISIBLE);
            placeholder.setVisibility(View.INVISIBLE);
            return;
        }
        imageView.setVisibility(View.INVISIBLE);
        placeholder.setVisibility(View.VISIBLE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = loadBlocking(url);
                if (bitmap != null) {
                    memoryCache.put(url, bitmap);
                }
                final Bitmap result = bitmap;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!url.equals(imageView.getTag())) {
                            return; // View was rebuilt/recycled for another app.
                        }
                        if (result != null) {
                            imageView.setImageBitmap(result);
                            imageView.setVisibility(View.VISIBLE);
                            placeholder.setVisibility(View.INVISIBLE);
                        }
                        // On failure the placeholder simply stays.
                    }
                });
            }
        });
    }

    private Bitmap loadBlocking(String url) {
        File cacheFile = new File(iconCacheDir(), HashUtil.sha256Hex(url) + ".img");
        try {
            if (cacheFile.isFile() && cacheFile.length() > 0) {
                Bitmap fromDisk = decodeFile(cacheFile);
                if (fromDisk != null) {
                    return fromDisk;
                }
                // Corrupt cache entry: drop it and re-download below.
                //noinspection ResultOfMethodCallIgnored
                cacheFile.delete();
            }
            byte[] bytes = Net.getBytes(url, MAX_ICON_BYTES);
            Bitmap bitmap = decodeBytes(bytes);
            if (bitmap != null) {
                writeCache(cacheFile, bytes);
            }
            return bitmap;
        } catch (IOException e) {
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    private File iconCacheDir() {
        File dir = new File(appContext.getFilesDir(), "icon-cache");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private void writeCache(File cacheFile, byte[] bytes) {
        File tmp = new File(cacheFile.getParentFile(), cacheFile.getName() + ".tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(bytes);
            out.flush();
            out.close();
            out = null;
            if (!tmp.renameTo(cacheFile)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (IOException e) {
            // Disk cache is best-effort; the memory cache still serves the UI.
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        } finally {
            Net.closeQuietly(out);
        }
    }

    private Bitmap decodeFile(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
    }

    private Bitmap decodeBytes(byte[] bytes) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }

    private int sampleSize(int width, int height) {
        int sample = 1;
        while (width / (sample * 2) >= MAX_ICON_PX || height / (sample * 2) >= MAX_ICON_PX) {
            sample *= 2;
        }
        return sample;
    }
}
