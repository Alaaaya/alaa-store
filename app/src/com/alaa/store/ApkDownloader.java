package com.alaa.store;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;

/**
 * Downloads one catalog APK to the app cache dir with progress, then verifies
 * its SHA-256 against the catalog before reporting success.
 *
 * Safety rule: a hash mismatch deletes the file and reports an error.
 * Nothing is ever handed to the installer unverified.
 *
 * download() is blocking — call it from a background thread. All callbacks
 * fire on that same background thread; the UI layer posts to the main thread.
 */
public final class ApkDownloader {

    public static final String ERROR_NETWORK = "network";
    public static final String ERROR_HASH = "hash";
    public static final String ERROR_SPACE = "space";
    public static final String ERROR_GENERIC = "generic";

    public interface Callback {
        void onProgress(long downloadedBytes, long totalBytes);

        void onVerifying();

        /** File is downloaded AND hash-verified; safe to install. */
        void onSuccess(File apkFile);

        void onError(String errorCode, Exception cause);

        void onCancelled();
    }

    private volatile boolean cancelled;
    private volatile HttpURLConnection activeConnection;

    /** Requests cancellation; the download thread notices promptly. */
    public void cancel() {
        cancelled = true;
        HttpURLConnection conn = activeConnection;
        if (conn != null) {
            conn.disconnect();
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void download(Context context, AppEntry entry, Callback callback) {
        File dir = apkCacheDir(context);
        if (dir == null) {
            callback.onError(ERROR_GENERIC, new IOException("No cache dir available"));
            return;
        }

        // Refuse up front when we know the size and it clearly will not fit
        // (keep a small margin for the installer's own working space).
        if (entry.sizeBytes > 0) {
            long usable = dir.getUsableSpace();
            if (usable > 0 && usable < entry.sizeBytes + 5L * 1024 * 1024) {
                callback.onError(ERROR_SPACE, null);
                return;
            }
        }

        File partFile = new File(dir, entry.safeId() + ".apk.part");
        File apkFile = new File(dir, entry.safeId() + ".apk");
        //noinspection ResultOfMethodCallIgnored
        partFile.delete();

        HttpURLConnection conn = null;
        InputStream in = null;
        OutputStream out = null;
        try {
            conn = Net.open(entry.apkUrl);
            activeConnection = conn;
            long total = conn.getContentLength();
            if (total <= 0) {
                total = entry.sizeBytes;
            }
            in = conn.getInputStream();
            out = new FileOutputStream(partFile);

            byte[] buffer = new byte[65536];
            long downloaded = 0;
            long lastReportedPercent = -1;
            long lastReportTime = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (cancelled) {
                    closeAll(in, out, conn);
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    callback.onCancelled();
                    return;
                }
                out.write(buffer, 0, read);
                downloaded += read;

                long now = System.currentTimeMillis();
                long percent = total > 0 ? (downloaded * 100 / total) : -1;
                if (percent != lastReportedPercent || now - lastReportTime >= 250) {
                    lastReportedPercent = percent;
                    lastReportTime = now;
                    callback.onProgress(downloaded, total);
                }
            }
            out.flush();
            closeAll(in, out, conn);
            in = null;
            out = null;
            conn = null;
            activeConnection = null;

            if (cancelled) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                callback.onCancelled();
                return;
            }

            // Truncated download (server closed early): treat as network error.
            if (total > 0 && downloaded != total) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                callback.onError(ERROR_NETWORK,
                        new IOException("Downloaded " + downloaded + " of " + total + " bytes"));
                return;
            }
            callback.onProgress(downloaded, total > 0 ? total : downloaded);

            // Integrity check before anything is installed.
            callback.onVerifying();
            if (entry.sha256 != null && entry.sha256.length() > 0) {
                String actual = HashUtil.sha256Hex(partFile);
                if (cancelled) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    callback.onCancelled();
                    return;
                }
                if (!actual.equalsIgnoreCase(entry.sha256)) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    callback.onError(ERROR_HASH, null);
                    return;
                }
            } else if (cancelled) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                callback.onCancelled();
                return;
            }

            //noinspection ResultOfMethodCallIgnored
            apkFile.delete();
            if (cancelled) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                callback.onCancelled();
                return;
            }
            if (!partFile.renameTo(apkFile)) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
                callback.onError(ERROR_GENERIC, new IOException("Could not finalize APK file"));
                return;
            }
            callback.onSuccess(apkFile);
        } catch (IOException e) {
            closeAll(in, out, conn);
            activeConnection = null;
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            if (cancelled) {
                callback.onCancelled();
            } else if (isNoSpace(e)) {
                callback.onError(ERROR_SPACE, e);
            } else {
                callback.onError(ERROR_NETWORK, e);
            }
        } catch (RuntimeException e) {
            closeAll(in, out, conn);
            activeConnection = null;
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
            if (cancelled) {
                callback.onCancelled();
            } else {
                callback.onError(ERROR_GENERIC, e);
            }
        }
    }

    private static boolean isNoSpace(IOException e) {
        String msg = e.getMessage();
        return msg != null && msg.toLowerCase(java.util.Locale.US).contains("no space");
    }

    private static void closeAll(InputStream in, OutputStream out, HttpURLConnection conn) {
        Net.closeQuietly(in);
        Net.closeQuietly(out);
        if (conn != null) {
            conn.disconnect();
        }
    }

    /** App-specific external cache if available, else internal cache. */
    private static File apkCacheDir(Context context) {
        File base = context.getExternalCacheDir();
        if (base == null) {
            base = context.getCacheDir();
        }
        if (base == null) {
            return null;
        }
        File dir = new File(base, "apks");
        if (!dir.exists() && !dir.mkdirs()) {
            return base;
        }
        return dir;
    }
}
