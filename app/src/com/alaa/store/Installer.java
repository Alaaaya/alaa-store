package com.alaa.store;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Installs a verified APK through the PackageInstaller session API.
 * Results (user confirmation, success, failure) arrive in InstallReceiver
 * via the PendingIntent handed to session.commit().
 *
 * installApk() does file I/O — call it from a background thread.
 */
public final class Installer {

    private Installer() {
    }

    /**
     * Whether this app may request package installs. Before API 26 the
     * per-app unknown-sources check does not exist, so always true.
     */
    public static boolean canInstall(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return true;
        }
        return context.getPackageManager().canRequestPackageInstalls();
    }

    /**
     * Creates a full-install session, streams the APK into it and commits.
     * The system then asks the user to confirm (STATUS_PENDING_USER_ACTION)
     * unless it can install silently.
     */
    public static void installApk(Context context, File apkFile, String packageName)
            throws IOException {
        PackageManager pm = context.getPackageManager();
        PackageInstaller installer = pm.getPackageInstaller();

        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        if (packageName != null && packageName.length() > 0) {
            params.setAppPackageName(packageName);
        }
        long size = apkFile.length();
        if (size > 0) {
            params.setSize(size);
        }

        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = null;
        try {
            session = installer.openSession(sessionId);
            OutputStream out = session.openWrite("base.apk", 0, size > 0 ? size : -1);
            try {
                InputStream in = new FileInputStream(apkFile);
                try {
                    byte[] buffer = new byte[65536];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                } finally {
                    Net.closeQuietly(in);
                }
                session.fsync(out);
            } finally {
                Net.closeQuietly(out);
            }

            Intent resultIntent = new Intent(context, InstallReceiver.class);
            resultIntent.setAction(InstallReceiver.ACTION_INSTALL_STATUS);
            resultIntent.putExtra(InstallReceiver.EXTRA_SESSION_ID, sessionId);
            resultIntent.putExtra(InstallReceiver.EXTRA_PACKAGE_NAME, packageName);

            // FLAG_MUTABLE (API 31+): the system must be able to fill in the
            // confirmation intent extra before sending this PendingIntent.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                    context, sessionId, resultIntent, flags);
            session.commit(pendingIntent.getIntentSender());
        } catch (IOException e) {
            abandonQuietly(installer, sessionId);
            throw e;
        } catch (RuntimeException e) {
            abandonQuietly(installer, sessionId);
            throw new IOException("Install session failed: " + e.getMessage(), e);
        } finally {
            if (session != null) {
                session.close();
            }
        }
    }

    private static void abandonQuietly(PackageInstaller installer, int sessionId) {
        try {
            installer.abandonSession(sessionId);
        } catch (RuntimeException ignored) {
            // Session may already be gone; nothing to clean up.
        }
    }
}
