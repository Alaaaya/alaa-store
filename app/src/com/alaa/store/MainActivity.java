package com.alaa.store;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Alaa Store — single-activity Android TV store.
 *
 * Screens are programmatic view trees swapped with setContentView():
 * loading / error / app grid / app details. Layout is always LTR (even in
 * Arabic) so D-pad order never flips; Arabic text still shapes RTL inside
 * its TextViews and is right-aligned in Arabic mode.
 *
 * Flow: fetch catalog JSON -> grid with Install/Update/Open states from
 * PackageManager -> details -> download APK with progress -> SHA-256 check
 * -> PackageInstaller session -> system confirmation -> refreshed states.
 */
public final class MainActivity extends Activity implements InstallReceiver.Listener {

    public static final String CATALOG_URL =
            "https://alaa-mirsa.duckdns.org/alaa-store/catalog.json";

    public static final String PREFS_NAME = "alaa_store";
    public static final String PREF_ARABIC = "arabic";

    private static final int SCREEN_LOADING = 0;
    private static final int SCREEN_ERROR = 1;
    private static final int SCREEN_GRID = 2;
    private static final int SCREEN_DETAILS = 3;
    private static final int SCREEN_VERSIONS = 4;

    private static final int STATE_INSTALL = 0;
    private static final int STATE_UPDATE = 1;
    private static final int STATE_OPEN = 2;

    private static final int PHASE_NONE = 0;
    private static final int PHASE_DOWNLOADING = 1;
    private static final int PHASE_VERIFYING = 2;
    private static final int PHASE_INSTALLING = 3;
    private static final int PHASE_CONFIRMING = 4;

    private static final int MAX_CATALOG_BYTES = 2 * 1024 * 1024;

    private Strings strings;
    private IconLoader iconLoader;

    private List<AppEntry> catalog = new ArrayList<AppEntry>();
    private boolean catalogLoaded;
    private boolean usingCache;
    private boolean catalogLoadInFlight;

    private int screen = SCREEN_LOADING;
    private int screenBeforeLoad = SCREEN_GRID;
    private AppEntry currentEntry;      // entry shown on the details screen
    private String focusedEntryId;      // grid focus to restore after rebuilds

    private AppEntry busyEntry;         // entry downloading/verifying/installing
    private int phase = PHASE_NONE;
    private ApkDownloader downloader;
    private long progressDone;
    private long progressTotal;

    private AppEntry pendingInstallEntry; // waiting on unknown-sources grant
    private boolean returnedFromSettings;
    private boolean hasPaused;

    // Live detail-screen widgets (null when another screen is showing).
    private ProgressBar detailProgressBar;
    private TextView detailProgressText;
    private TextView detailStatusText;
    private Button detailCancelButton;
    private ScrollView gridScrollView;

    // ------------------------------------------------------------------ life

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new ColorDrawable(Ui.BG));
        getWindow().getDecorView().setBackgroundColor(Ui.BG);
        Ui.initFonts(this);
        iconLoader = new IconLoader(this);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        strings = new Strings(prefs.getBoolean(PREF_ARABIC, true)); // Arabic default

        InstallReceiver.setListener(this);
        loadCatalog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Returning from the unknown-sources settings screen: if the user
        // granted the permission, continue the install they asked for.
        if (pendingInstallEntry != null && returnedFromSettings) {
            returnedFromSettings = false;
            AppEntry entry = pendingInstallEntry;
            pendingInstallEntry = null;
            hasPaused = false;
            if (Installer.canInstall(this)) {
                final AppEntry toInstall = entry;
                findViewById(android.R.id.content).post(new Runnable() {
                    @Override
                    public void run() {
                        if (currentEntry == null
                                || !currentEntry.id.equals(toInstall.id)) {
                            showDetails(baseEntry(toInstall));
                        }
                        startDownload(toInstall);
                    }
                });
                return;
            }
            Toast.makeText(this, strings.unknownSourcesBody, Toast.LENGTH_LONG).show();
        }
        // Refresh Install/Update/Open after returning from the installer
        // confirmation, another app, or Settings. Skip while busy: the
        // install receiver drives the UI then.
        if (hasPaused && catalogLoaded && busyEntry == null
                && (screen == SCREEN_GRID || screen == SCREEN_DETAILS
                        || screen == SCREEN_VERSIONS)) {
            rebuildCurrent();
        }
        hasPaused = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        hasPaused = true;
    }

    @Override
    protected void onDestroy() {
        InstallReceiver.clearListener(this);
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation") // onBackPressed: still the simple route for a TV remote
    public void onBackPressed() {
        if (screen == SCREEN_VERSIONS && currentEntry != null) {
            showDetails(currentEntry);
        } else if (screen == SCREEN_DETAILS) {
            showGrid();
        } else if (screen == SCREEN_GRID) {
            confirmExit();
        } else {
            finish();
        }
    }

    // --------------------------------------------------------------- catalog

    private void loadCatalog() {
        if (catalogLoadInFlight) {
            return;
        }
        catalogLoadInFlight = true;
        if (screen != SCREEN_LOADING) {
            screenBeforeLoad = screen;
        }
        showLoading();

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String json = Net.getString(CATALOG_URL, MAX_CATALOG_BYTES);
                    List<AppEntry> parsed = AppEntry.parseCatalog(json);
                    writeCatalogCache(json);
                    final List<AppEntry> sorted = sortSelfFirst(parsed);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            catalogLoadInFlight = false;
                            catalog = sorted;
                            catalogLoaded = true;
                            usingCache = false;
                            refreshCurrentEntryFromCatalog();
                            screen = screenBeforeLoad == SCREEN_VERSIONS && currentEntry != null
                                    ? SCREEN_VERSIONS
                                    : screenBeforeLoad == SCREEN_DETAILS && currentEntry != null
                                    ? SCREEN_DETAILS : SCREEN_GRID;
                            rebuildCurrent();
                        }
                    });
                } catch (IOException e) {
                    onCatalogLoadFailed();
                } catch (JSONException e) {
                    onCatalogLoadFailed();
                }
            }
        }, "catalog-fetch").start();
    }

    /** Runs on the fetch thread. Falls back to cache, then to an error screen. */
    private void onCatalogLoadFailed() {
        List<AppEntry> cached = null;
        String cachedJson = readCatalogCache();
        if (cachedJson != null) {
            try {
                cached = sortSelfFirst(AppEntry.parseCatalog(cachedJson));
            } catch (JSONException ignored) {
                cached = null;
            }
        }
        final List<AppEntry> fallback = cached;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                catalogLoadInFlight = false;
                if (catalogLoaded) {
                    // Refresh failed but we already have a list: keep it.
                    usingCache = true;
                    screen = screenBeforeLoad == SCREEN_VERSIONS && currentEntry != null
                            ? SCREEN_VERSIONS
                            : screenBeforeLoad == SCREEN_DETAILS && currentEntry != null
                            ? SCREEN_DETAILS : SCREEN_GRID;
                    rebuildCurrent();
                    Toast.makeText(MainActivity.this, strings.usingCacheNotice,
                            Toast.LENGTH_LONG).show();
                } else if (fallback != null) {
                    catalog = fallback;
                    catalogLoaded = true;
                    usingCache = true;
                    screen = SCREEN_GRID;
                    rebuildCurrent();
                } else {
                    screen = SCREEN_ERROR;
                    rebuildCurrent();
                }
            }
        });
    }

    /** The store's own entry is pinned first; catalog order kept otherwise. */
    private List<AppEntry> sortSelfFirst(List<AppEntry> entries) {
        List<AppEntry> sorted = new ArrayList<AppEntry>(entries.size());
        for (AppEntry e : entries) {
            if (e.isSelf(getPackageName())) {
                sorted.add(e);
            }
        }
        for (AppEntry e : entries) {
            if (!e.isSelf(getPackageName())) {
                sorted.add(e);
            }
        }
        return sorted;
    }

    /** After a refresh, point the details screen at the fresh entry object. */
    private void refreshCurrentEntryFromCatalog() {
        if (currentEntry == null) {
            return;
        }
        for (AppEntry e : catalog) {
            if (e.id.equals(currentEntry.id)) {
                currentEntry = e;
                return;
            }
        }
        currentEntry = null;
    }

    private File catalogCacheFile() {
        return new File(getFilesDir(), "catalog-cache.json");
    }

    private void writeCatalogCache(String json) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(catalogCacheFile());
            out.write(json.getBytes("UTF-8"));
            out.flush();
        } catch (IOException ignored) {
            // Cache is best-effort; a failed write must not fail the load.
        } finally {
            Net.closeQuietly(out);
        }
    }

    private String readCatalogCache() {
        File file = catalogCacheFile();
        if (!file.isFile()) {
            return null;
        }
        InputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                if (out.size() > MAX_CATALOG_BYTES) {
                    return null;
                }
            }
            return new String(out.toByteArray(), "UTF-8");
        } catch (IOException e) {
            return null;
        } finally {
            Net.closeQuietly(in);
        }
    }

    // --------------------------------------------------------- shared chrome

    /** Root column: charcoal bg, forced LTR, overscan-safe padding. */
    private LinearLayout rootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 48), Ui.dp(this, 28), Ui.dp(this, 48), Ui.dp(this, 20));
        detailProgressBar = null;
        detailProgressText = null;
        detailStatusText = null;
        detailCancelButton = null;
        gridScrollView = null;
        return root;
    }

    private LinearLayout buildHeader(boolean showRefresh) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, "Alaa Store", 30f, Ui.GOLD, Ui.bold());
        TextView subtitle = Ui.text(this, "متجر علاء", 17f, Ui.TEXT_MUTED, Ui.medium());
        titles.addView(title);
        titles.addView(subtitle);
        header.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button languageButton = Ui.button(this, strings.languageToggle, false);
        languageButton.setContentDescription(strings.languageToggle);
        languageButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleLanguage();
            }
        });
        header.addView(languageButton);

        if (showRefresh) {
            Button refreshButton = Ui.button(this, strings.refresh, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 16);
            refreshButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    loadCatalog();
                }
            });
            header.addView(refreshButton, lp);
        }
        return header;
    }

    private View buildNoticeBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.rounded(this, Ui.CARD, Ui.GOLD, 1f, 12f));
        bar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 10));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = Ui.dp(this, 16);
        bar.setLayoutParams(barLp);

        TextView notice = Ui.text(this, strings.usingCacheNotice, 16f, Ui.GOLD_LIGHT, Ui.medium());
        alignForLanguage(notice);
        bar.addView(notice, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button retry = Ui.button(this, strings.retry, true);
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        retryLp.leftMargin = Ui.dp(this, 16);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadCatalog();
            }
        });
        bar.addView(retry, retryLp);
        return bar;
    }

    private TextView buildFooter() {
        TextView footer = Ui.text(this, strings.footerHint, 14f, Ui.TEXT_MUTED, Ui.regular());
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, Ui.dp(this, 12), 0, 0);
        return footer;
    }

    /** Arabic text right-aligns, English left-aligns; containers stay LTR. */
    private void alignForLanguage(TextView tv) {
        if (strings.arabic) {
            tv.setGravity(Gravity.RIGHT);
            tv.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_END);
        } else {
            tv.setGravity(Gravity.LEFT);
            tv.setTextAlignment(View.TEXT_ALIGNMENT_TEXT_START);
        }
    }

    private void requestFocusLater(final View view) {
        if (view == null) {
            return;
        }
        view.post(new Runnable() {
            @Override
            public void run() {
                view.requestFocus();
            }
        });
    }

    private void toggleLanguage() {
        boolean arabic = !strings.arabic;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit().putBoolean(PREF_ARABIC, arabic).apply();
        strings = new Strings(arabic);
        rebuildCurrent();
    }

    private void rebuildCurrent() {
        switch (screen) {
            case SCREEN_DETAILS:
                if (currentEntry != null) {
                    showDetails(currentEntry);
                } else {
                    showGrid();
                }
                break;
            case SCREEN_VERSIONS:
                if (currentEntry != null) {
                    showVersions(currentEntry);
                } else {
                    showGrid();
                }
                break;
            case SCREEN_ERROR:
                showError();
                break;
            case SCREEN_LOADING:
                showLoading();
                break;
            case SCREEN_GRID:
            default:
                showGrid();
                break;
        }
    }

    // --------------------------------------------------------------- screens

    private void showLoading() {
        screen = SCREEN_LOADING;
        LinearLayout root = rootLayout();
        root.addView(buildHeader(false));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(Ui.GOLD));
        center.addView(spinner, new LinearLayout.LayoutParams(
                Ui.dp(this, 64), Ui.dp(this, 64)));
        TextView label = Ui.text(this, strings.loadingCatalog, 20f, Ui.TEXT, Ui.medium());
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Ui.dp(this, 24), 0, 0);
        center.addView(label);
        root.addView(center, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(buildFooter());
        setContentView(root);
    }

    private void showError() {
        screen = SCREEN_ERROR;
        LinearLayout root = rootLayout();
        root.addView(buildHeader(false));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        TextView message = Ui.text(this, strings.catalogError, 20f, Ui.TEXT, Ui.medium());
        message.setGravity(Gravity.CENTER);
        center.addView(message);

        Button retry = Ui.button(this, strings.retry, true);
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        retryLp.topMargin = Ui.dp(this, 28);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadCatalog();
            }
        });
        center.addView(retry, retryLp);
        root.addView(center, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(buildFooter());
        setContentView(root);
        requestFocusLater(retry);
    }

    private void showGrid() {
        screen = SCREEN_GRID;
        LinearLayout root = rootLayout();
        root.addView(buildHeader(true));
        if (usingCache) {
            root.addView(buildNoticeBar());
        }

        if (catalog.isEmpty()) {
            LinearLayout center = new LinearLayout(this);
            center.setOrientation(LinearLayout.VERTICAL);
            center.setGravity(Gravity.CENTER);
            TextView empty = Ui.text(this, strings.noApps, 20f, Ui.TEXT, Ui.medium());
            empty.setGravity(Gravity.CENTER);
            center.addView(empty);
            Button retry = Ui.button(this, strings.retry, true);
            LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            retryLp.topMargin = Ui.dp(this, 28);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    loadCatalog();
                }
            });
            center.addView(retry, retryLp);
            root.addView(center, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(buildFooter());
            setContentView(root);
            requestFocusLater(retry);
            return;
        }

        // Column count from the real display width in dp (TV densities vary).
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float widthDp = dm.widthPixels / dm.density;
        float availableDp = widthDp - 96f; // 48dp overscan padding each side
        int columns = (int) (availableDp / 215f);
        if (columns < 2) columns = 2;
        if (columns > 6) columns = 6;
        int cardWidthPx = Ui.dp(this, availableDp / columns - 16f);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
        gridScrollView = scroll;

        GridLayout grid = new GridLayout(this);
        grid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        grid.setColumnCount(columns);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);

        View firstCard = null;
        View focusCard = null;
        for (final AppEntry entry : catalog) {
            View card = makeCard(entry, cardWidthPx);
            grid.addView(card);
            if (firstCard == null) {
                firstCard = card;
            }
            if (entry.id.equals(focusedEntryId)) {
                focusCard = card;
            }
        }
        scroll.addView(grid, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildFooter());
        setContentView(root);
        requestFocusLater(focusCard != null ? focusCard : firstCard);
    }

    private View makeCard(final AppEntry entry, int cardWidthPx) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 16));
        card.setBackground(Ui.focusableBackground(this, Ui.CARD, Ui.CARD_FOCUSED, 16f));
        Ui.makeFocusable(card);
        card.setContentDescription(strings.appName(entry));

        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = cardWidthPx;
        lp.height = Ui.dp(this, 292);
        int margin = Ui.dp(this, 8);
        lp.setMargins(margin, margin, margin, margin);
        card.setLayoutParams(lp);

        card.addView(iconTile(entry, 104));

        TextView name = Ui.text(this, strings.appName(entry), 20f, Ui.TEXT, Ui.medium());
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(0, Ui.dp(this, 14), 0, 0);
        card.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String meta = strings.versionLabel + " " + strings.formatVersion(entry);
        if (entry.sizeBytes > 0) {
            meta += "  •  " + strings.formatMb(entry.sizeBytes);
        }
        TextView metaView = Ui.text(this, meta, 14f, Ui.TEXT_MUTED, Ui.regular());
        metaView.setGravity(Gravity.CENTER);
        metaView.setSingleLine(true);
        metaView.setEllipsize(TextUtils.TruncateAt.END);
        metaView.setPadding(0, Ui.dp(this, 4), 0, 0);
        card.addView(metaView);

        long installedCode = installedVersionCode(entry.packageName);
        String installedLine;
        if (installedCode >= 0) {
            installedLine = strings.installedVersionLabel + ": "
                    + installedVersionName(entry.packageName, installedCode);
        } else {
            installedLine = strings.notInstalled;
        }
        TextView installedView = Ui.text(this, installedLine, 13f, Ui.TEXT_MUTED, Ui.regular());
        installedView.setGravity(Gravity.CENTER);
        installedView.setSingleLine(true);
        installedView.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(installedView);

        // Status badge (+ self marker for the store's own entry).
        LinearLayout badges = new LinearLayout(this);
        badges.setOrientation(LinearLayout.HORIZONTAL);
        badges.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        badges.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams badgesLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgesLp.topMargin = Ui.dp(this, 12);
        badges.addView(statusBadge(entry));
        if (entry.isSelf(getPackageName())) {
            TextView self = Ui.badge(this, strings.selfBadge, Ui.CARD_FOCUSED, Ui.GOLD);
            LinearLayout.LayoutParams selfLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            selfLp.leftMargin = Ui.dp(this, 8);
            badges.addView(self, selfLp);
        }
        card.addView(badges, badgesLp);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                focusedEntryId = entry.id;
                showDetails(entry);
            }
        });
        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(final View v, boolean hasFocus) {
                if (!hasFocus) {
                    return;
                }
                focusedEntryId = entry.id;
                // Keep the focused card fully on screen while D-padding.
                final ScrollView scroll = gridScrollView;
                if (scroll != null) {
                    scroll.post(new Runnable() {
                        @Override
                        public void run() {
                            v.requestRectangleOnScreen(
                                    new Rect(0, 0, v.getWidth(), v.getHeight()), false);
                        }
                    });
                }
            }
        });
        return card;
    }

    /** Icon with a gold initial-letter placeholder behind it while loading. */
    private FrameLayout iconTile(AppEntry entry, int sizeDp) {
        FrameLayout frame = new FrameLayout(this);
        int sizePx = Ui.dp(this, sizeDp);
        frame.setLayoutParams(new LinearLayout.LayoutParams(sizePx, sizePx));

        String name = strings.appName(entry);
        String letter = name.length() > 0
                ? name.substring(0, 1).toUpperCase(java.util.Locale.US) : "?";
        TextView placeholder = Ui.text(this, letter, sizeDp * 0.42f,
                Ui.TEXT_ON_GOLD, Ui.bold());
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setBackground(Ui.rounded(this, Ui.GOLD, 0, 0f, 20f));
        frame.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(Ui.rounded(this, Ui.CARD_FOCUSED, 0, 0f, 20f));
        image.setContentDescription(name);
        frame.addView(image, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        iconLoader.load(entry.iconUrl, image, placeholder);
        return frame;
    }

    private TextView statusBadge(AppEntry entry) {
        if (busyEntry != null && busyEntry.id.equals(entry.id)) {
            return Ui.badge(this, phaseLabel(), Ui.GOLD, Ui.TEXT_ON_GOLD);
        }
        int state = stateFor(entry);
        if (state == STATE_OPEN) {
            return Ui.badge(this, strings.open, Ui.GREEN, Ui.TEXT);
        }
        if (state == STATE_UPDATE) {
            return Ui.badge(this, strings.update, 0xFFD98E2B, Ui.TEXT_ON_GOLD);
        }
        return Ui.badge(this, strings.install, Ui.GOLD, Ui.TEXT_ON_GOLD);
    }

    private String phaseLabel() {
        switch (phase) {
            case PHASE_VERIFYING:
                return strings.verifying;
            case PHASE_INSTALLING:
            case PHASE_CONFIRMING:
                return strings.installing;
            case PHASE_DOWNLOADING:
            default:
                return strings.downloading;
        }
    }

    private void showDetails(final AppEntry entry) {
        screen = SCREEN_DETAILS;
        currentEntry = entry;
        focusedEntryId = entry.id;

        LinearLayout root = rootLayout();
        root.addView(buildHeader(true));
        if (usingCache) {
            root.addView(buildNoticeBar());
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        content.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 8));

        // Left column: big icon + status badge. Always on the left (LTR).
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        left.addView(iconTile(entry, 216));
        LinearLayout leftBadges = new LinearLayout(this);
        leftBadges.setOrientation(LinearLayout.HORIZONTAL);
        leftBadges.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        leftBadges.setGravity(Gravity.CENTER);
        leftBadges.addView(statusBadge(entry));
        if (entry.isSelf(getPackageName())) {
            TextView self = Ui.badge(this, strings.selfBadge, Ui.CARD_FOCUSED, Ui.GOLD);
            LinearLayout.LayoutParams selfLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            selfLp.leftMargin = Ui.dp(this, 8);
            leftBadges.addView(self, selfLp);
        }
        LinearLayout.LayoutParams leftBadgesLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        leftBadgesLp.topMargin = Ui.dp(this, 18);
        left.addView(leftBadges, leftBadgesLp);
        content.addView(left, new LinearLayout.LayoutParams(
                Ui.dp(this, 264), ViewGroup.LayoutParams.WRAP_CONTENT));

        // Right column: name, meta, description, actions, progress.
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rightLp.leftMargin = Ui.dp(this, 40);

        TextView name = Ui.text(this, strings.appName(entry), 36f, Ui.TEXT, Ui.bold());
        alignForLanguage(name);
        right.addView(name);

        String meta = strings.versionLabel + ": " + strings.formatVersion(entry);
        if (entry.sizeBytes > 0) {
            meta += "    " + strings.sizeLabel + ": " + strings.formatMb(entry.sizeBytes);
        }
        TextView metaView = Ui.text(this, meta, 17f, Ui.TEXT_MUTED, Ui.regular());
        alignForLanguage(metaView);
        metaView.setPadding(0, Ui.dp(this, 8), 0, 0);
        right.addView(metaView);

        TextView packageView = Ui.text(this,
                strings.packageLabel + ": " + entry.packageName,
                14f, Ui.TEXT_MUTED, Ui.regular());
        alignForLanguage(packageView);
        right.addView(packageView);

        long installedCode = installedVersionCode(entry.packageName);
        int state = stateFor(entry);
        String installedLine;
        int installedColor = Ui.TEXT_MUTED;
        if (installedCode >= 0) {
            installedLine = strings.installedVersionLabel + ": "
                    + installedVersionName(entry.packageName, installedCode);
            if (state == STATE_UPDATE) {
                installedLine += "  •  " + strings.updateAvailable;
                installedColor = Ui.GOLD_LIGHT;
            }
        } else {
            installedLine = strings.notInstalled;
        }
        TextView installedView = Ui.text(this, installedLine, 16f, installedColor, Ui.medium());
        alignForLanguage(installedView);
        installedView.setPadding(0, Ui.dp(this, 6), 0, 0);
        right.addView(installedView);

        String description = strings.description(entry);
        if (description.length() > 0) {
            TextView desc = Ui.text(this, description, 18f, Ui.TEXT, Ui.regular());
            alignForLanguage(desc);
            desc.setLineSpacing(0f, 1.25f);
            desc.setPadding(0, Ui.dp(this, 18), 0, 0);
            right.addView(desc);
        }

        // Status line for errors / confirm prompts.
        detailStatusText = Ui.text(this, "", 16f, Ui.GOLD_LIGHT, Ui.medium());
        alignForLanguage(detailStatusText);
        detailStatusText.setPadding(0, Ui.dp(this, 18), 0, 0);
        detailStatusText.setVisibility(View.GONE);
        right.addView(detailStatusText);

        // Download progress: bar + "xx% • downloaded MB / total MB".
        detailProgressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        detailProgressBar.setMax(100);
        detailProgressBar.setProgressTintList(ColorStateList.valueOf(Ui.GOLD));
        detailProgressBar.setProgressBackgroundTintList(
                ColorStateList.valueOf(Ui.CARD_FOCUSED));
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 10));
        progressLp.topMargin = Ui.dp(this, 16);
        detailProgressBar.setLayoutParams(progressLp);
        detailProgressBar.setVisibility(View.GONE);
        right.addView(detailProgressBar);

        detailProgressText = Ui.text(this, "", 16f, Ui.TEXT_MUTED, Ui.regular());
        alignForLanguage(detailProgressText);
        detailProgressText.setPadding(0, Ui.dp(this, 8), 0, 0);
        detailProgressText.setVisibility(View.GONE);
        right.addView(detailProgressText);

        // Actions row: primary, cancel (while downloading), back. LTR order.
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.topMargin = Ui.dp(this, 28);
        actions.setLayoutParams(actionsLp);

        boolean busyThis = busyEntry != null && busyEntry.id.equals(entry.id);
        boolean busyOther = busyEntry != null && !busyThis;

        String primaryLabel = state == STATE_OPEN ? strings.open
                : state == STATE_UPDATE ? strings.update : strings.install;
        final Button primary = Ui.button(this, busyThis ? phaseLabel() : primaryLabel, true);
        primary.setEnabled(!busyThis && !busyOther);
        primary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                primaryAction(entry);
            }
        });
        actions.addView(primary);

        detailCancelButton = null;
        if (busyThis && phase == PHASE_DOWNLOADING) {
            detailCancelButton = Ui.button(this, strings.cancel, false);
            LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cancelLp.leftMargin = Ui.dp(this, 16);
            detailCancelButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (downloader != null) {
                        downloader.cancel();
                    }
                    v.setEnabled(false);
                    ((Button) v).setText(strings.cancelling);
                }
            });
            actions.addView(detailCancelButton, cancelLp);
        }

        Button back = Ui.button(this, strings.back, false);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.leftMargin = Ui.dp(this, 16);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showGrid();
            }
        });
        actions.addView(back, backLp);
        right.addView(actions);

        // Versions button, under the actions row. Everything else unchanged.
        Button versionsButton = Ui.button(this, strings.versions, false);
        LinearLayout.LayoutParams versionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        versionsLp.topMargin = Ui.dp(this, 16);
        versionsButton.setEnabled(!busyThis && !busyOther);
        versionsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showVersions(entry);
            }
        });
        right.addView(versionsButton, versionsLp);

        if (busyOther) {
            setDetailStatus(strings.alreadyDownloading, Ui.GOLD_LIGHT);
        }

        content.addView(right, rightLp);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildFooter());
        setContentView(root);

        if (busyThis) {
            updateProgressUi();
            requestFocusLater(detailCancelButton != null ? detailCancelButton : back);
        } else {
            requestFocusLater(primary);
        }
    }

    // --------------------------------------------------------- versions list

    /** Catalog entry for this id (details always show the stable entry). */
    private AppEntry baseEntry(AppEntry entry) {
        for (AppEntry e : catalog) {
            if (e.id.equals(entry.id)) {
                return e;
            }
        }
        return entry;
    }

    private void showVersions(final AppEntry entry) {
        screen = SCREEN_VERSIONS;
        currentEntry = entry;
        focusedEntryId = entry.id;

        LinearLayout root = rootLayout();
        root.addView(buildHeader(true));
        if (usingCache) {
            root.addView(buildNoticeBar());
        }

        TextView title = Ui.text(this,
                strings.appName(entry) + "  •  " + strings.versions,
                28f, Ui.TEXT, Ui.bold());
        alignForLanguage(title);
        title.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 4));
        root.addView(title);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        long installedCode = installedVersionCode(entry.packageName);
        View firstRow = null;
        for (final AppEntry.Version version : entry.versionsNewestFirst()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 24), Ui.dp(this, 16),
                    Ui.dp(this, 24), Ui.dp(this, 16));
            row.setBackground(Ui.focusableBackground(this, Ui.CARD, Ui.CARD_FOCUSED, 14f));
            Ui.makeFocusable(row);
            row.setContentDescription(strings.versionLabel(version));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = Ui.dp(this, 12);
            row.setLayoutParams(rowLp);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView label = Ui.text(this, strings.versionLabel(version),
                    20f, Ui.TEXT, Ui.medium());
            alignForLanguage(label);
            texts.addView(label);
            String meta = strings.versionCodeLabel + " " + version.versionCode;
            if (version.sizeBytes > 0) {
                meta += "  •  " + strings.formatMb(version.sizeBytes);
            }
            TextView metaView = Ui.text(this, meta, 14f, Ui.TEXT_MUTED, Ui.regular());
            alignForLanguage(metaView);
            texts.addView(metaView);
            row.addView(texts, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (version.test) {
                TextView test = Ui.badge(this, strings.testBadge,
                        0xFFD98E2B, Ui.TEXT_ON_GOLD);
                LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                testLp.leftMargin = Ui.dp(this, 12);
                row.addView(test, testLp);
            }
            if (installedCode >= 0 && version.versionCode == installedCode) {
                TextView installed = Ui.badge(this, strings.installedVersionLabel,
                        Ui.GREEN, Ui.TEXT);
                LinearLayout.LayoutParams installedLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                installedLp.leftMargin = Ui.dp(this, 12);
                row.addView(installed, installedLp);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (busyEntry != null) {
                        Toast.makeText(MainActivity.this,
                                strings.alreadyDownloading, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // Same download -> SHA-256 -> installer flow as the
                    // primary button, for the chosen version.
                    startInstallFlow(entry.withVersion(version));
                }
            });
            list.addView(row);
            if (firstRow == null) {
                firstRow = row;
            }
        }

        Button back = Ui.button(this, strings.back, false);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.topMargin = Ui.dp(this, 8);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDetails(entry);
            }
        });
        list.addView(back, backLp);

        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildFooter());
        setContentView(root);
        requestFocusLater(firstRow != null ? firstRow : back);
    }

    // ------------------------------------------------------ installed states

    /** Installed versionCode, or -1 when the package is not installed. */
    private long installedVersionCode(String packageName) {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(packageName, 0);
            if (Build.VERSION.SDK_INT >= 28) {
                return info.getLongVersionCode();
            }
            //noinspection deprecation
            return info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return -1L;
        }
    }

    private String installedVersionName(String packageName, long installedCode) {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(packageName, 0);
            if (info.versionName != null && info.versionName.length() > 0) {
                return info.versionName;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // Fall through to the code.
        }
        return String.valueOf(installedCode);
    }

    private int stateFor(AppEntry entry) {
        long installed = installedVersionCode(entry.packageName);
        if (installed < 0) {
            return STATE_INSTALL;
        }
        if (entry.versionCode > installed) {
            return STATE_UPDATE;
        }
        return STATE_OPEN;
    }

    // -------------------------------------------------------------- actions

    private void primaryAction(AppEntry entry) {
        if (busyEntry != null) {
            Toast.makeText(this, strings.alreadyDownloading, Toast.LENGTH_SHORT).show();
            return;
        }
        if (stateFor(entry) == STATE_OPEN) {
            openApp(entry);
        } else {
            startInstallFlow(entry);
        }
    }

    private void openApp(AppEntry entry) {
        PackageManager pm = getPackageManager();
        Intent intent = pm.getLeanbackLaunchIntentForPackage(entry.packageName);
        if (intent == null) {
            intent = pm.getLaunchIntentForPackage(entry.packageName);
        }
        if (intent == null) {
            Toast.makeText(this, strings.errorOpenFailed, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, strings.errorOpenFailed, Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(this, strings.errorOpenFailed, Toast.LENGTH_LONG).show();
        }
    }

    private void startInstallFlow(final AppEntry entry) {
        if (!Installer.canInstall(this)) {
            pendingInstallEntry = entry;
            new AlertDialog.Builder(this)
                    .setTitle(strings.unknownSourcesTitle)
                    .setMessage(strings.unknownSourcesBody)
                    .setPositiveButton(strings.openSettings,
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    openUnknownSourcesSettings();
                                }
                            })
                    .setNegativeButton(strings.cancel,
                            new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    pendingInstallEntry = null;
                                }
                            })
                    .show();
            return;
        }
        startDownload(entry);
    }

    private void openUnknownSourcesSettings() {
        returnedFromSettings = true;
        if (Build.VERSION.SDK_INT >= 26) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            intent.setData(Uri.parse("package:" + getPackageName()));
            try {
                startActivity(intent);
                return;
            } catch (ActivityNotFoundException ignored) {
                // Fall through to the generic settings screen.
            } catch (RuntimeException ignored) {
                // Fall through to the generic settings screen.
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
        } catch (RuntimeException e) {
            returnedFromSettings = false;
            pendingInstallEntry = null;
            Toast.makeText(this, strings.errorGeneric, Toast.LENGTH_LONG).show();
        }
    }

    // --------------------------------------------------- download + install

    private void startDownload(final AppEntry entry) {
        if (busyEntry != null) {
            Toast.makeText(this, strings.alreadyDownloading, Toast.LENGTH_SHORT).show();
            return;
        }
        busyEntry = entry;
        phase = PHASE_DOWNLOADING;
        progressDone = 0;
        progressTotal = entry.sizeBytes;
        downloader = new ApkDownloader();
        final ApkDownloader activeDownloader = downloader;

        if (currentEntry != null && currentEntry.id.equals(entry.id)
                && (screen == SCREEN_DETAILS || screen == SCREEN_VERSIONS)) {
            // Progress lives on the details screen (stable entry shown,
            // even when a specific older/test version is downloading).
            showDetails(baseEntry(entry));
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                activeDownloader.download(getApplicationContext(), entry,
                        new ApkDownloader.Callback() {
                            @Override
                            public void onProgress(long downloaded, long total) {
                                progressDone = downloaded;
                                if (total > 0) {
                                    progressTotal = total;
                                }
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        updateProgressUi();
                                    }
                                });
                            }

                            @Override
                            public void onVerifying() {
                                phase = PHASE_VERIFYING;
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshBusyUi(entry);
                                    }
                                });
                            }

                            @Override
                            public void onSuccess(final File apkFile) {
                                // Hash already verified by the downloader.
                                // Stream into a PackageInstaller session on
                                // this same background thread.
                                phase = PHASE_INSTALLING;
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshBusyUi(entry);
                                    }
                                });
                                try {
                                    Installer.installApk(getApplicationContext(),
                                            apkFile, entry.packageName);
                                    // Result arrives via InstallReceiver.
                                } catch (IOException e) {
                                    onInstallStartFailed(entry, e);
                                }
                            }

                            @Override
                            public void onError(final String errorCode, Exception cause) {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        onDownloadError(entry, errorCode);
                                    }
                                });
                            }

                            @Override
                            public void onCancelled() {
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        clearBusy();
                                        Toast.makeText(MainActivity.this,
                                                strings.downloadCancelled,
                                                Toast.LENGTH_SHORT).show();
                                        rebuildCurrent();
                                    }
                                });
                            }
                        });
            }
        }, "apk-download").start();
    }

    /** Rebuilds the visible screen so phase changes (cancel button etc.) show. */
    private void refreshBusyUi(AppEntry entry) {
        if (screen == SCREEN_DETAILS && currentEntry != null
                && currentEntry.id.equals(entry.id)) {
            showDetails(baseEntry(entry));
        } else if (screen == SCREEN_GRID) {
            showGrid();
        }
    }

    private void updateProgressUi() {
        if (detailProgressBar == null || detailProgressText == null) {
            return;
        }
        if (screen != SCREEN_DETAILS || currentEntry == null || busyEntry == null
                || !currentEntry.id.equals(busyEntry.id)) {
            return;
        }
        detailProgressBar.setVisibility(View.VISIBLE);
        detailProgressText.setVisibility(View.VISIBLE);
        if (phase == PHASE_DOWNLOADING) {
            detailProgressBar.setIndeterminate(false);
            int percent = progressTotal > 0
                    ? (int) Math.min(100, progressDone * 100 / progressTotal) : 0;
            detailProgressBar.setProgress(percent);
            String totalText = progressTotal > 0 ? strings.formatMb(progressTotal) : "…";
            detailProgressText.setText(percent + "%  •  "
                    + strings.formatMb(progressDone) + " / " + totalText);
        } else {
            detailProgressBar.setIndeterminate(true);
            detailProgressText.setText(phase == PHASE_CONFIRMING
                    ? strings.confirmOnScreen : phaseLabel());
        }
    }

    private void setDetailStatus(String text, int color) {
        if (detailStatusText == null) {
            return;
        }
        detailStatusText.setText(text);
        detailStatusText.setTextColor(color);
        detailStatusText.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
    }

    private void clearBusy() {
        busyEntry = null;
        phase = PHASE_NONE;
        downloader = null;
        progressDone = 0;
        progressTotal = 0;
    }

    private void onDownloadError(AppEntry entry, String errorCode) {
        clearBusy();
        String message;
        if (ApkDownloader.ERROR_HASH.equals(errorCode)) {
            message = strings.errorHashMismatch;
        } else if (ApkDownloader.ERROR_SPACE.equals(errorCode)) {
            message = strings.errorNoSpace;
        } else if (ApkDownloader.ERROR_NETWORK.equals(errorCode)) {
            message = strings.errorNetwork;
        } else {
            message = strings.errorGeneric;
        }
        rebuildCurrent();
        // Hash mismatch and friends get a clear dialog, never a silent fail.
        showMessageDialog(strings.appName(entry), message);
    }

    private void onInstallStartFailed(final AppEntry entry, final IOException cause) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                clearBusy();
                rebuildCurrent();
                String message = strings.errorInstallFailed;
                if (cause.getMessage() != null && cause.getMessage().length() > 0) {
                    message += " (" + cause.getMessage() + ")";
                }
                showMessageDialog(strings.appName(entry), message);
            }
        });
    }

    /** PackageInstaller results, forwarded by InstallReceiver. */
    @Override
    public void onInstallStatus(final int status, final String message,
                                final String packageName) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    phase = PHASE_CONFIRMING;
                    if (screen == SCREEN_DETAILS && busyEntry != null
                            && currentEntry != null
                            && currentEntry.id.equals(busyEntry.id)) {
                        updateProgressUi();
                        setDetailStatus(strings.confirmOnScreen, Ui.GOLD_LIGHT);
                    }
                    return;
                }
                AppEntry finished = busyEntry;
                clearBusy();
                if (status == PackageInstaller.STATUS_SUCCESS) {
                    Toast.makeText(MainActivity.this, strings.installSuccess,
                            Toast.LENGTH_LONG).show();
                    rebuildCurrent(); // primary button becomes Open
                } else {
                    rebuildCurrent();
                    String text = strings.errorInstallFailed;
                    if (finished != null
                            && finished.versionCode < installedVersionCode(
                                    finished.packageName)) {
                        // Downgrade: Android refuses older-over-newer.
                        text += " " + strings.downgradeHint;
                    }
                    if (message != null && message.length() > 0) {
                        text += " (" + message + ")";
                    }
                    String title = finished != null
                            ? strings.appName(finished) : strings.storeTitle;
                    showMessageDialog(title, text);
                }
            }
        });
    }

    // ---------------------------------------------------------------- misc

    private void showMessageDialog(String title, String message) {
        if (isFinishing()) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(strings.ok, null)
                .show();
    }

    private void confirmExit() {
        new AlertDialog.Builder(this)
                .setTitle(strings.exitTitle)
                .setMessage(strings.exitBody)
                .setPositiveButton(strings.exitYes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        finish();
                    }
                })
                .setNegativeButton(strings.exitNo, null)
                .show();
    }
}
