package com.alaa.store;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * Receives PackageInstaller session results.
 *
 * STATUS_PENDING_USER_ACTION carries the system confirmation intent, which we
 * launch immediately. Success/failure are forwarded to MainActivity when it
 * is alive (so it can refresh Install/Update/Open states), otherwise shown
 * as a toast. MainActivity also refreshes states on resume, so a result that
 * arrives while the UI is gone is still reflected when the user returns.
 */
public final class InstallReceiver extends BroadcastReceiver {

    public static final String ACTION_INSTALL_STATUS = "com.alaa.store.INSTALL_STATUS";
    public static final String EXTRA_SESSION_ID = "com.alaa.store.SESSION_ID";
    public static final String EXTRA_PACKAGE_NAME = "com.alaa.store.PACKAGE_NAME";

    public interface Listener {
        void onInstallStatus(int status, String message, String packageName);
    }

    private static volatile Listener listener;

    public static void setListener(Listener newListener) {
        listener = newListener;
    }

    public static void clearListener(Listener expected) {
        if (listener == expected) {
            listener = null;
        }
    }

    @Override
    @SuppressWarnings("deprecation") // getParcelableExtra(String): fine on all APIs we target
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        int status = intent.getIntExtra(
                PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME);

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmIntent = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmIntent != null) {
                confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirmIntent);
                } catch (RuntimeException e) {
                    // If the confirmation screen cannot open, tell the UI so it
                    // does not sit on "Installing…" forever.
                    notifyListener(PackageInstaller.STATUS_FAILURE, message, packageName, context);
                    return;
                }
            }
            notifyListener(status, message, packageName, context);
            return;
        }

        notifyListener(status, message, packageName, context);
    }

    private void notifyListener(int status, String message, String packageName, Context context) {
        Listener current = listener;
        if (current != null) {
            current.onInstallStatus(status, message, packageName);
            return;
        }
        // UI is gone: at least tell the user what happened.
        SharedPreferences prefs =
                context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE);
        Strings strings = new Strings(prefs.getBoolean(MainActivity.PREF_ARABIC, true));
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, strings.installSuccess, Toast.LENGTH_LONG).show();
        } else if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            String text = strings.errorInstallFailed;
            if (message != null && message.length() > 0) {
                text = text + " (" + message + ")";
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show();
        }
    }
}
