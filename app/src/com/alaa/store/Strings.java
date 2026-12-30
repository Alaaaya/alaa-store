package com.alaa.store;

import java.util.Locale;

/**
 * All user-visible strings, Arabic (default) and English.
 * No strings.xml (except app_name): the language toggle swaps this object and
 * the UI is rebuilt, so every label comes from here.
 */
public final class Strings {

    public final boolean arabic;

    public final String storeTitle;        // header, always bilingual in the UI
    public final String languageToggle;    // label of the toggle button itself
    public final String refresh;
    public final String retry;
    public final String loadingCatalog;
    public final String catalogError;
    public final String usingCacheNotice;
    public final String noApps;
    public final String footerHint;

    public final String install;
    public final String update;
    public final String open;
    public final String back;
    public final String cancel;
    public final String cancelling;
    public final String selfBadge;
    public final String versionLabel;
    public final String sizeLabel;
    public final String packageLabel;
    public final String installedVersionLabel;
    public final String notInstalled;
    public final String updateAvailable;
    public final String versions;
    public final String testBadge;
    public final String versionCodeLabel;
    public final String downgradeHint;

    public final String downloading;
    public final String verifying;
    public final String installing;
    public final String confirmOnScreen;
    public final String downloadCancelled;
    public final String alreadyDownloading;

    public final String errorNetwork;
    public final String errorHashMismatch;
    public final String errorHashMissing;
    public final String errorNoSpace;
    public final String errorInstallFailed;
    public final String installSuccess;
    public final String errorOpenFailed;
    public final String errorGeneric;

    public final String unknownSourcesTitle;
    public final String unknownSourcesBody;
    public final String openSettings;

    public final String exitTitle;
    public final String exitBody;
    public final String exitYes;
    public final String exitNo;
    public final String ok;

    public final String searchHint;
    public final String searchClear;
    public final String searchEmpty;
    public final String tabAll;
    public final String tabUpdates;
    public final String tabInstalled;
    public final String updatesEmpty;
    public final String installedEmpty;
    public final String catAll;
    public final String catStore;
    public final String catPlayers;
    public final String catLaunchers;
    public final String catOther;
    public final String sortLabel;
    public final String sortName;
    public final String sortNewest;
    public final String sortSize;
    public final String settings;
    public final String queue;
    public final String queueTitle;
    public final String queueEmpty;
    public final String queueQueued;
    public final String queueDone;
    public final String queueFailed;
    public final String updateAll;
    public final String whatsNew;
    public final String retryDownload;
    public final String themeLabel;
    public final String themeGold;
    public final String themeMidnight;
    public final String themeLight;
    public final String themeAmoled;
    public final String themeContrast;
    public final String themeOcean;
    public final String languageLabel;
    public final String clearFinished;
    public final String queuedToast;

    public Strings(boolean arabic) {
        this.arabic = arabic;
        if (arabic) {
            storeTitle = "متجر علاء";
            languageToggle = "English";
            refresh = "تحديث القائمة";
            retry = "إعادة المحاولة";
            loadingCatalog = "عم نجيب قائمة التطبيقات…";
            catalogError = "ما قدرنا نجيب قائمة التطبيقات. تأكد من الإنترنت وحاول مرة تانية.";
            usingCacheNotice = "غير متصل / محفوظة";
            noApps = "ما في تطبيقات بالقائمة حالياً.";
            footerHint = "الأسهم للتنقّل  •  OK للاختيار  •  زر الرجوع للخلف";

            install = "تثبيت";
            update = "تحديث";
            open = "فتح";
            back = "رجوع";
            cancel = "إلغاء";
            cancelling = "عم نلغي…";
            selfBadge = "المتجر نفسه";
            versionLabel = "الإصدار";
            sizeLabel = "الحجم";
            packageLabel = "الحزمة";
            installedVersionLabel = "المثبّت عندك";
            notInstalled = "مو مثبّت";
            updateAvailable = "في تحديث جديد";
            versions = "الإصدارات";
            testBadge = "تجريبي";
            versionCodeLabel = "رمز الإصدار";
            downgradeHint = "هالإصدار أقدم من المثبّت عندك، وأندرويد بيرفض تنزيل إصدار أقدم فوق الأحدث. احذف التطبيق الحالي أولاً وبعدين ثبّت هالإصدار.";

            downloading = "عم ينزّل…";
            verifying = "عم نتحقق من الملف…";
            installing = "عم يتثبّت…";
            confirmOnScreen = "أكّد التثبيت من الشاشة يلي طلعتلك.";
            downloadCancelled = "توقّف التنزيل.";
            alreadyDownloading = "في تنزيل شغّال، استنّى ليخلص.";

            errorNetwork = "صار خطأ بالتنزيل. تأكد من الإنترنت وحاول مرة تانية.";
            errorHashMismatch = "الملف المنزّل ما طابق بصمة التحقق (SHA-256)، فحذفناه وما ثبّتناه. حاول مرة تانية.";
            errorHashMissing = "ما في بصمة SHA-256 بهالإدخال بالكتالوج، فحذفنا الملف وما ثبّتناه. حاول مرة تانية.";
            errorNoSpace = "ما في مساحة كافية على الجهاز لتنزيل هالتطبيق.";
            errorInstallFailed = "فشل التثبيت.";
            installSuccess = "تم التثبيت بنجاح.";
            errorOpenFailed = "ما قدرنا نفتح هالتطبيق.";
            errorGeneric = "صار خطأ غير متوقع. حاول مرة تانية.";

            unknownSourcesTitle = "لازم تسمح بالتثبيت";
            unknownSourcesBody = "حتى يثبّت المتجر التطبيقات، فعّل خيار «السماح من هذا المصدر» لمتجر علاء من الإعدادات، وبعدين ارجع لهون ورح نكمل لحالنا.";
            openSettings = "فتح الإعدادات";

            exitTitle = "تطلع من المتجر؟";
            exitBody = "متأكد بدك تطلع من متجر علاء؟";
            exitYes = "إيه، اطلع";
            exitNo = "لا، خليك";
            ok = "تمام";

            searchHint = "بحث بالاسم أو الوصف";
            searchClear = "مسح البحث";
            searchEmpty = "ما في تطبيقات تطابق هالبحث.";
            tabAll = "الكل";
            tabUpdates = "تحديثات متاحة";
            tabInstalled = "المثبّتة";
            updatesEmpty = "ما في تحديثات متاحة حالياً.";
            installedEmpty = "ما في تطبيقات من المتجر مثبّتة حالياً.";
            catAll = "كل الفئات";
            catStore = "المتجر";
            catPlayers = "المشغّلات";
            catLaunchers = "الشاشات الرئيسية";
            catOther = "أخرى";
            sortLabel = "ترتيب";
            sortName = "الاسم";
            sortNewest = "الأحدث";
            sortSize = "الحجم";
            settings = "الإعدادات";
            queue = "الطابور";
            queueTitle = "طابور التنزيل";
            queueEmpty = "الطابور فاضي.";
            queueQueued = "بالانتظار";
            queueDone = "تم";
            queueFailed = "فشل";
            updateAll = "تحديث الكل";
            whatsNew = "شو الجديد";
            retryDownload = "إعادة التنزيل";
            themeLabel = "المظهر";
            themeGold = "ذهبي";
            themeMidnight = "ليلي هادئ";
            themeLight = "فاتح";
            themeAmoled = "أسود AMOLED";
            themeContrast = "تباين عالي";
            themeOcean = "أزرق محيطي";
            languageLabel = "اللغة";
            clearFinished = "مسح المنتهي";
            queuedToast = "انضاف للتنزيل، ورح يبلّش دوره.";
        } else {
            storeTitle = "Alaa Store";
            languageToggle = "العربية";
            refresh = "Refresh";
            retry = "Retry";
            loadingCatalog = "Loading the app list…";
            catalogError = "Could not load the app list. Check your connection and try again.";
            usingCacheNotice = "Offline / cached";
            noApps = "No apps in the list right now.";
            footerHint = "Arrows to move  •  OK to select  •  Back to go back";

            install = "Install";
            update = "Update";
            open = "Open";
            back = "Back";
            cancel = "Cancel";
            cancelling = "Cancelling…";
            selfBadge = "This store";
            versionLabel = "Version";
            sizeLabel = "Size";
            packageLabel = "Package";
            installedVersionLabel = "Installed";
            notInstalled = "Not installed";
            updateAvailable = "Update available";
            versions = "Versions";
            testBadge = "Test";
            versionCodeLabel = "versionCode";
            downgradeHint = "This version is older than the one installed, and Android refuses to install an older version over a newer one. Uninstall the current app first, then install this version.";

            downloading = "Downloading…";
            verifying = "Verifying the file…";
            installing = "Installing…";
            confirmOnScreen = "Confirm the installation on the screen that appeared.";
            downloadCancelled = "Download cancelled.";
            alreadyDownloading = "A download is already running. Please wait.";

            errorNetwork = "Download failed. Check your connection and try again.";
            errorHashMismatch = "The downloaded file did not match its SHA-256 checksum, so it was deleted and not installed. Please try again.";
            errorHashMissing = "This catalog entry has no SHA-256 checksum, so the file was deleted and not installed. Please try again.";
            errorNoSpace = "Not enough free space on this device to download this app.";
            errorInstallFailed = "Installation failed.";
            installSuccess = "Installed successfully.";
            errorOpenFailed = "Could not open this app.";
            errorGeneric = "Something went wrong. Please try again.";

            unknownSourcesTitle = "Allow installs first";
            unknownSourcesBody = "To let the store install apps, enable \"Allow from this source\" for Alaa Store in Settings, then come back here and we will continue automatically.";
            openSettings = "Open Settings";

            exitTitle = "Leave the store?";
            exitBody = "Are you sure you want to leave Alaa Store?";
            exitYes = "Yes, leave";
            exitNo = "Stay";
            ok = "OK";

            searchHint = "Search by name or description";
            searchClear = "Clear search";
            searchEmpty = "No apps match this search.";
            tabAll = "All";
            tabUpdates = "Updates available";
            tabInstalled = "Installed";
            updatesEmpty = "No updates available right now.";
            installedEmpty = "No store apps are installed right now.";
            catAll = "All categories";
            catStore = "Store";
            catPlayers = "Players";
            catLaunchers = "Launchers";
            catOther = "Other";
            sortLabel = "Sort";
            sortName = "Name";
            sortNewest = "Newest";
            sortSize = "Size";
            settings = "Settings";
            queue = "Queue";
            queueTitle = "Download queue";
            queueEmpty = "The queue is empty.";
            queueQueued = "Queued";
            queueDone = "Done";
            queueFailed = "Failed";
            updateAll = "Update all";
            whatsNew = "What's new";
            retryDownload = "Retry download";
            themeLabel = "Theme";
            themeGold = "Gold";
            themeMidnight = "Midnight Dark";
            themeLight = "Light";
            themeAmoled = "AMOLED Black";
            themeContrast = "High Contrast";
            themeOcean = "Ocean Blue";
            languageLabel = "Language";
            clearFinished = "Clear finished";
            queuedToast = "Added to the download queue.";
        }
    }

    public String themeName(String id) {
        if (Ui.THEME_MIDNIGHT.equals(id)) return themeMidnight;
        if (Ui.THEME_LIGHT.equals(id)) return themeLight;
        if (Ui.THEME_AMOLED.equals(id)) return themeAmoled;
        if (Ui.THEME_CONTRAST.equals(id)) return themeContrast;
        if (Ui.THEME_OCEAN.equals(id)) return themeOcean;
        return themeGold;
    }

    public String categoryName(String id) {
        if (CatalogQuery.CAT_ALL.equals(id)) return catAll;
        if (CatalogQuery.CAT_STORE.equals(id)) return catStore;
        if (CatalogQuery.CAT_PLAYERS.equals(id)) return catPlayers;
        if (CatalogQuery.CAT_LAUNCHERS.equals(id)) return catLaunchers;
        if (CatalogQuery.CAT_OTHER.equals(id)) return catOther;
        return id;
    }

    public String sortLabelFor(String id) {
        if (CatalogQuery.SORT_NEWEST.equals(id)) return sortNewest;
        if (CatalogQuery.SORT_SIZE.equals(id)) return sortSize;
        return sortName;
    }

    /** Catalog changelog if present; otherwise empty (caller may fall back). */
    public String changelog(AppEntry e) {
        String primary = arabic ? e.changelogAr : e.changelogEn;
        String secondary = arabic ? e.changelogEn : e.changelogAr;
        if (primary != null && primary.length() > 0) return primary;
        if (secondary != null && secondary.length() > 0) return secondary;
        return "";
    }

    /** App display name in the current language, with fallback to the other. */
    public String appName(AppEntry e) {
        String primary = arabic ? e.nameAr : e.nameEn;
        String secondary = arabic ? e.nameEn : e.nameAr;
        if (primary != null && primary.length() > 0) return primary;
        if (secondary != null && secondary.length() > 0) return secondary;
        return e.id;
    }

    /** App description in the current language, with fallback to the other. */
    public String description(AppEntry e) {
        String primary = arabic ? e.descriptionAr : e.descriptionEn;
        String secondary = arabic ? e.descriptionEn : e.descriptionAr;
        if (primary != null && primary.length() > 0) return primary;
        if (secondary != null && secondary.length() > 0) return secondary;
        return "";
    }

    /** "64.1 MB" (or Arabic unit). One decimal, locale-stable digits. */
    public String formatMb(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        String num = String.format(Locale.US, "%.1f", mb);
        return arabic ? num + " ميغابايت" : num + " MB";
    }

    /** Version-row label: custom label if given, else the version name. */
    public String versionLabel(AppEntry.Version v) {
        String label = arabic ? v.labelAr : v.labelEn;
        if (label != null && label.length() > 0) {
            return label;
        }
        String other = arabic ? v.labelEn : v.labelAr;
        if (other != null && other.length() > 0) {
            return other;
        }
        if (v.versionName != null && v.versionName.length() > 0) {
            return versionLabel + " " + v.versionName;
        }
        return versionLabel + " " + v.versionCode;
    }

    /** Small offline banner: "offline / cached at <time>". */
    public String offlineCachedAt(String time) {
        if (time == null || time.length() == 0) {
            return usingCacheNotice;
        }
        return arabic ? ("غير متصل / محفوظة في " + time)
                : ("Offline / cached at " + time);
    }

    /** Queue/details failure text for a download error code. */
    public String downloadError(String errorCode) {
        if (ApkDownloader.ERROR_HASH.equals(errorCode)) {
            return errorHashMismatch;
        }
        if (ApkDownloader.ERROR_HASH_MISSING.equals(errorCode)) {
            return errorHashMissing;
        }
        if (ApkDownloader.ERROR_SPACE.equals(errorCode)) {
            return errorNoSpace;
        }
        if (ApkDownloader.ERROR_NETWORK.equals(errorCode)) {
            return errorNetwork;
        }
        return queueFailed;
    }

    /** Version display: prefer versionName, fall back to versionCode. */
    public String formatVersion(AppEntry e) {
        if (e.versionName != null && e.versionName.length() > 0) {
            return e.versionName;
        }
        return String.valueOf(e.versionCode);
    }
}
