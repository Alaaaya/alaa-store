package com.alaa.store;

/**
 * Installed-vs-catalog version comparison. Pure logic so unit tests can
 * cover update detection without PackageManager.
 */
public final class UpdateCheck {

    private UpdateCheck() {
    }

    /** True when the package is installed and the catalog build is newer. */
    public static boolean updateAvailable(long catalogVersionCode, long installedVersionCode) {
        return installedVersionCode >= 0 && catalogVersionCode > installedVersionCode;
    }

    public static boolean isInstalled(long installedVersionCode) {
        return installedVersionCode >= 0;
    }
}
