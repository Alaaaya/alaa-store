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
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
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
 * loading / error / app grid / details / versions / queue / settings.
 * Layout is always LTR so D-pad order never flips; Arabic text still shapes
 * RTL inside its TextViews and is right-aligned in Arabic mode.
 */
public final class MainActivity extends Activity implements InstallReceiver.Listener {

    public static final String CATALOG_URL =
            "https://alaa-mirsa.duckdns.org/alaa-store/catalog.json";

    public static final String PREFS_NAME = "alaa_store";
    public static final String PREF_ARABIC = "arabic";
    public static final String PREF_THEME = "theme";

    private static final int SCREEN_LOADING = 0;
    private static final int SCREEN_ERROR = 1;
    private static final int SCREEN_GRID = 2;
    private static final int SCREEN_DETAILS = 3;
    private static final int SCREEN_VERSIONS = 4;
    private static final int SCREEN_QUEUE = 5;
    private static final int SCREEN_SETTINGS = 6;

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
    private AppEntry currentEntry;
    private String focusedEntryId;

    private AppEntry busyEntry;
    private int phase = PHASE_NONE;
    private ApkDownloader downloader;
    private long progressDone;
    private long progressTotal;
    private final DownloadQueue downloadQueue = new DownloadQueue();

    private String searchQuery = "";
    private String gridTab = CatalogQuery.TAB_ALL;
    private String gridCategory = CatalogQuery.CAT_ALL;
    private String gridSort = CatalogQuery.SORT_NAME;
    private boolean searchFieldFocused;
    private boolean searchRebuild;
    private int searchSelection;
    private ProgressBar queueProgressBar;
    private TextView queueProgressText;
    private String queueProgressEntryId;

    private AppEntry pendingInstallEntry;
    private boolean returnedFromSettings;
    private boolean hasPaused;

    private ProgressBar detailProgressBar;
    private TextView detailProgressText;
    private TextView detailStatusText;
    private Button detailCancelButton;
    private ScrollView gridScrollView;
    private EditText searchField;

    private final CatalogQuery.InstalledLookup installedLookup =
            new CatalogQuery.InstalledLookup() {
                @Override
                public long installedVersionCode(String packageName) {
                    return MainActivity.this.installedVersionCode(packageName);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.initFonts(this);
        iconLoader = new IconLoader(this);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        strings = new Strings(prefs.getBoolean(PREF_ARABIC, true));
        Ui.applyTheme(prefs.getString(PREF_THEME, Ui.THEME_GOLD));
        applyWindowChrome();

        InstallReceiver.setListener(this);
        loadCatalog();
    }

    private void applyWindowChrome() {
        getWindow().setBackgroundDrawable(new ColorDrawable(Ui.BG));
        getWindow().getDecorView().setBackgroundColor(Ui.BG);
    }

    @Override
    protected void onResume() {
        super.onResume();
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
                        enqueueAndPump(toInstall);
                    }
                });
                return;
            }
            Toast.makeText(this, strings.unknownSourcesBody, Toast.LENGTH_LONG).show();
        }
        // Warm resume from HOME should not rebuild the whole grid: that
        // extra view inflation showed up as a warm-start regression.
        // Details/versions still refresh Install/Update/Open after installs.
        if (hasPaused && catalogLoaded && busyEntry == null
                && (screen == SCREEN_DETAILS || screen == SCREEN_VERSIONS
                        || screen == SCREEN_QUEUE)) {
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
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (screen == SCREEN_VERSIONS && currentEntry != null) {
            showDetails(currentEntry);
        } else if (screen == SCREEN_DETAILS || screen == SCREEN_QUEUE
                || screen == SCREEN_SETTINGS) {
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
                            restoreScreenAfterLoad();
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

    private void restoreScreenAfterLoad() {
        if (screenBeforeLoad == SCREEN_VERSIONS && currentEntry != null) {
            screen = SCREEN_VERSIONS;
        } else if (screenBeforeLoad == SCREEN_DETAILS && currentEntry != null) {
            screen = SCREEN_DETAILS;
        } else if (screenBeforeLoad == SCREEN_QUEUE) {
            screen = SCREEN_QUEUE;
        } else if (screenBeforeLoad == SCREEN_SETTINGS) {
            screen = SCREEN_SETTINGS;
        } else {
            screen = SCREEN_GRID;
        }
        rebuildCurrent();
    }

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
                    usingCache = true;
                    restoreScreenAfterLoad();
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

    private LinearLayout rootLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 40), Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 12));
        detailProgressBar = null;
        detailProgressText = null;
        detailStatusText = null;
        detailCancelButton = null;
        gridScrollView = null;
        searchField = null;
        queueProgressBar = null;
        queueProgressText = null;
        queueProgressEntryId = null;
        return root;
    }

    private LinearLayout buildHeader(boolean showRefresh) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, "Alaa Store", 26f, Ui.GOLD, Ui.bold());
        title.setGravity(Gravity.LEFT);
        TextView subtitle = Ui.text(this, "متجر علاء", 17f, Ui.TEXT_MUTED, Ui.medium());
        // Keep the Arabic subtitle under the Latin title. A MATCH_PARENT
        // subtitle let RTL shaping park "متجر علاء" on the far right.
        subtitle.setGravity(Gravity.LEFT);
        titles.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titles.addView(subtitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        header.addView(titles, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        header.addView(headerButton(strings.settings, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        }));
        int open = downloadQueue.openCount();
        String queueLabel = open > 0 ? strings.queue + " (" + open + ")" : strings.queue;
        LinearLayout.LayoutParams qlp = headerBtnLp();
        header.addView(headerButton(queueLabel, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQueue();
            }
        }), qlp);

        Button languageButton = Ui.button(this, strings.languageToggle, false);
        languageButton.setContentDescription(strings.languageToggle);
        languageButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleLanguage();
            }
        });
        header.addView(languageButton, headerBtnLp());

        if (showRefresh) {
            Button refreshButton = Ui.button(this, strings.refresh, false);
            refreshButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    loadCatalog();
                }
            });
            header.addView(refreshButton, headerBtnLp());
        }
        return header;
    }

    private LinearLayout.LayoutParams headerBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 12);
        return lp;
    }

    private Button headerButton(String label, View.OnClickListener click) {
        Button b = Ui.button(this, label, false);
        b.setOnClickListener(click);
        return b;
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
        footer.setPadding(0, Ui.dp(this, 6), 0, 0);
        return footer;
    }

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
            int attempts;

            @Override
            public void run() {
                if (view.requestFocus() || view.isFocused()) {
                    return;
                }
                attempts++;
                if (attempts < 8 && view.isAttachedToWindow()) {
                    view.postDelayed(this, 40);
                }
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

    private void applyTheme(String id) {
        Ui.applyTheme(id);
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit().putString(PREF_THEME, Ui.currentTheme()).apply();
        applyWindowChrome();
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
            case SCREEN_QUEUE:
                showQueue();
                break;
            case SCREEN_SETTINGS:
                showSettings();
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

    private List<AppEntry> visibleEntries() {
        List<AppEntry> filtered = CatalogQuery.filter(
                catalog, searchQuery, gridTab, gridCategory, installedLookup);
        CatalogQuery.sort(filtered, gridSort, strings.arabic);
        if (CatalogQuery.SORT_NAME.equals(gridSort)
                && CatalogQuery.TAB_ALL.equals(gridTab)
                && (searchQuery == null || searchQuery.trim().length() == 0)
                && CatalogQuery.CAT_ALL.equals(gridCategory)) {
            return sortSelfFirst(filtered);
        }
        return filtered;
    }

    private void showGrid() {
        screen = SCREEN_GRID;
        LinearLayout root = rootLayout();
        root.addView(buildHeader(true));
        if (usingCache) {
            root.addView(buildNoticeBar());
        }
        root.addView(buildBrowseBar());

        if (catalog.isEmpty()) {
            root.addView(emptyCenter(strings.noApps, true));
            root.addView(buildFooter());
            setContentView(root);
            return;
        }

        List<AppEntry> visible = visibleEntries();
        if (visible.isEmpty()) {
            String msg = strings.searchEmpty;
            if (CatalogQuery.TAB_UPDATES.equals(gridTab)
                    && (searchQuery == null || searchQuery.trim().length() == 0)) {
                msg = strings.updatesEmpty;
            } else if (CatalogQuery.TAB_INSTALLED.equals(gridTab)
                    && (searchQuery == null || searchQuery.trim().length() == 0)) {
                msg = strings.installedEmpty;
            }
            LinearLayout empty = emptyCenter(msg, false);
            if (searchQuery != null && searchQuery.trim().length() > 0) {
                Button clear = Ui.button(this, strings.searchClear, true);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(this, 20);
                clear.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        searchQuery = "";
                        showGrid();
                    }
                });
                empty.addView(clear, lp);
                root.addView(empty, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                root.addView(buildFooter());
                setContentView(root);
                // Keep the caret in the search field while the user is typing.
                // Focusing Clear here dropped every character after the first.
                if (searchFieldFocused && searchField != null) {
                    restoreSearchFocus();
                } else {
                    searchRebuild = false;
                    requestFocusLater(clear);
                }
                return;
            }
            root.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(buildFooter());
            setContentView(root);
            requestFocusLater(searchField);
            return;
        }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        float widthDp = dm.widthPixels / dm.density;
        float availableDp = widthDp - 96f;
        int columns = (int) (availableDp / 215f);
        if (columns < 2) columns = 2;
        if (columns > 6) columns = 6;
        int cardWidthPx = Ui.dp(this, availableDp / columns - 16f);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
        gridScrollView = scroll;

        GridLayout grid = new GridLayout(this);
        grid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        grid.setColumnCount(columns);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);

        View firstCard = null;
        View focusCard = null;
        for (final AppEntry entry : visible) {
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
        if (searchFieldFocused && searchField != null) {
            restoreSearchFocus();
        } else {
            searchRebuild = false;
            requestFocusLater(focusCard != null ? focusCard : firstCard);
        }
    }

    private void restoreSearchFocus() {
        final EditText field = searchField;
        if (field == null) {
            searchRebuild = false;
            return;
        }
        final int selection = searchSelection;
        field.post(new Runnable() {
            @Override
            public void run() {
                field.requestFocus();
                int end = field.getText() != null ? field.getText().length() : 0;
                int at = selection < 0 ? end : Math.min(selection, end);
                field.setSelection(at);
                searchRebuild = false;
            }
        });
    }

    private LinearLayout emptyCenter(String message, boolean withRetry) {
        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        TextView empty = Ui.text(this, message, 20f, Ui.TEXT, Ui.medium());
        empty.setGravity(Gravity.CENTER);
        center.addView(empty);
        if (withRetry) {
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
            requestFocusLater(retry);
        }
        return center;
    }

    private View buildBrowseBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = Ui.dp(this, 12);
        bar.setLayoutParams(barLp);

        searchField = new EditText(this);
        searchField.setHint(strings.searchHint);
        searchField.setText(searchQuery);
        searchField.setTextColor(Ui.TEXT);
        searchField.setHintTextColor(Ui.TEXT_MUTED);
        searchField.setTextSize(18f);
        searchField.setTypeface(Ui.medium());
        searchField.setSingleLine(true);
        searchField.setFocusable(true);
        searchField.setFocusableInTouchMode(true);
        searchField.setBackground(Ui.focusableBackground(this, Ui.CARD, Ui.CARD_FOCUSED, 12f));
        searchField.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        searchField.setMinHeight(Ui.dp(this, 44));
        if (strings.arabic) {
            searchField.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        } else {
            searchField.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        }
        searchField.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                // Rebuilding the grid detaches this field and would otherwise
                // clear the flag before the replacement field is focused.
                if (!hasFocus && searchRebuild) {
                    return;
                }
                searchFieldFocused = hasFocus;
            }
        });
        searchField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String next = s != null ? s.toString() : "";
                if (next.equals(searchQuery)) {
                    return;
                }
                searchQuery = next;
                searchFieldFocused = true;
                searchRebuild = true;
                if (searchField != null) {
                    searchSelection = searchField.getSelectionEnd();
                    searchField.post(new Runnable() {
                        @Override
                        public void run() {
                            if (screen == SCREEN_GRID) {
                                showGrid();
                            }
                        }
                    });
                }
            }
        });
        bar.addView(searchField, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        bar.addView(chipRow(tabChips()), chipRowLp());
        LinearLayout filters = chipLine();
        LinearLayout cats = categoryChips();
        for (int i = 0; i < cats.getChildCount(); i++) {
            View child = cats.getChildAt(i);
            cats.removeView(child);
            filters.addView(child);
            i--;
        }
        TextView sortLab = Ui.text(this, strings.sortLabel, 15f, Ui.TEXT_MUTED, Ui.medium());
        sortLab.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), 0);
        filters.addView(sortLab);
        LinearLayout sorts = sortChips();
        // skip the sort label already added by sortChips()
        for (int i = 1; i < sorts.getChildCount(); i++) {
            View child = sorts.getChildAt(i);
            sorts.removeView(child);
            filters.addView(child);
            i--;
        }
        bar.addView(chipRow(filters), chipRowLp());
        return bar;
    }

    private LinearLayout.LayoutParams chipRowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        return lp;
    }

    private HorizontalScrollView chipRow(LinearLayout row) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        hsv.addView(row);
        return hsv;
    }

    private LinearLayout tabChips() {
        LinearLayout row = chipLine();
        int updates = CatalogQuery.updateCount(catalog, installedLookup);
        row.addView(chip(strings.tabAll, CatalogQuery.TAB_ALL.equals(gridTab), new Runnable() {
            @Override public void run() { gridTab = CatalogQuery.TAB_ALL; showGrid(); }
        }));
        String updatesLabel = strings.tabUpdates + " (" + updates + ")";
        row.addView(chip(updatesLabel, CatalogQuery.TAB_UPDATES.equals(gridTab), new Runnable() {
            @Override public void run() { gridTab = CatalogQuery.TAB_UPDATES; showGrid(); }
        }));
        row.addView(chip(strings.tabInstalled, CatalogQuery.TAB_INSTALLED.equals(gridTab), new Runnable() {
            @Override public void run() { gridTab = CatalogQuery.TAB_INSTALLED; showGrid(); }
        }));
        if (updates > 0) {
            row.addView(chip(strings.updateAll, false, new Runnable() {
                @Override public void run() { updateAll(); }
            }));
        }
        return row;
    }

    private LinearLayout categoryChips() {
        LinearLayout row = chipLine();
        List<String> ids = CatalogQuery.categoryIds(catalog);
        for (int i = 0; i < ids.size(); i++) {
            final String id = ids.get(i);
            row.addView(chip(strings.categoryName(id), id.equals(gridCategory), new Runnable() {
                @Override public void run() { gridCategory = id; showGrid(); }
            }));
        }
        return row;
    }

    private LinearLayout sortChips() {
        LinearLayout row = chipLine();
        TextView label = Ui.text(this, strings.sortLabel, 16f, Ui.TEXT_MUTED, Ui.medium());
        label.setPadding(0, Ui.dp(this, 10), Ui.dp(this, 12), 0);
        row.addView(label);
        final String[] sorts = new String[]{
                CatalogQuery.SORT_NAME, CatalogQuery.SORT_NEWEST, CatalogQuery.SORT_SIZE
        };
        for (int i = 0; i < sorts.length; i++) {
            final String id = sorts[i];
            row.addView(chip(strings.sortLabelFor(id), id.equals(gridSort), new Runnable() {
                @Override public void run() { gridSort = id; showGrid(); }
            }));
        }
        return row;
    }

    private LinearLayout chipLine() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private Button chip(String label, boolean selected, final Runnable action) {
        Button b = Ui.button(this, label, selected);
        b.setMinWidth(Ui.dp(this, 88));
        b.setMinimumWidth(Ui.dp(this, 88));
        b.setMinHeight(Ui.dp(this, 40));
        b.setMinimumHeight(Ui.dp(this, 40));
        b.setTextSize(15f);
        b.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 10);
        b.setLayoutParams(lp);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchFieldFocused = false;
                action.run();
            }
        });
        return b;
    }

    private View makeCard(final AppEntry entry, int cardWidthPx) {
        LinearLayout card = new Ui.FocusLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        card.setBackground(Ui.focusableBackground(this, Ui.CARD, Ui.CARD_FOCUSED, 16f));
        Ui.makeFocusable(card);
        card.setContentDescription(strings.appName(entry));

        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = cardWidthPx;
        lp.height = Ui.dp(this, 248);
        int margin = Ui.dp(this, 8);
        lp.setMargins(margin, margin, margin, margin);
        card.setLayoutParams(lp);

        card.addView(iconTile(entry, 72));

        TextView name = Ui.text(this, strings.appName(entry), 18f, Ui.TEXT, Ui.medium());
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
                if (CatalogQuery.TAB_INSTALLED.equals(gridTab)
                        && stateFor(entry) == STATE_OPEN) {
                    openApp(entry);
                } else {
                    showDetails(entry);
                }
            }
        });
        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(final View v, boolean hasFocus) {
                if (!hasFocus) {
                    return;
                }
                focusedEntryId = entry.id;
                searchFieldFocused = false;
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
        DownloadQueue.Item item = downloadQueue.find(entry.id);
        if (item != null && !item.isFinished()) {
            if (item.state == DownloadQueue.QUEUED) {
                return Ui.badge(this, strings.queueQueued, Ui.CARD_FOCUSED, Ui.GOLD);
            }
            return Ui.badge(this, phaseLabel(), Ui.GOLD, Ui.TEXT_ON_GOLD);
        }
        if (busyEntry != null && busyEntry.id.equals(entry.id)) {
            return Ui.badge(this, phaseLabel(), Ui.GOLD, Ui.TEXT_ON_GOLD);
        }
        int state = stateFor(entry);
        if (state == STATE_OPEN) {
            return Ui.badge(this, strings.open, Ui.GREEN, Ui.BADGE_ON_GREEN);
        }
        if (state == STATE_UPDATE) {
            return Ui.badge(this, strings.update, Ui.UPDATE_FILL, Ui.BADGE_ON_UPDATE);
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

        String whatsNew = whatsNewText(entry, state);
        if (whatsNew.length() > 0) {
            TextView heading = Ui.text(this, strings.whatsNew, 18f, Ui.GOLD, Ui.bold());
            alignForLanguage(heading);
            heading.setPadding(0, Ui.dp(this, 16), 0, 0);
            right.addView(heading);
            TextView body = Ui.text(this, whatsNew, 17f, Ui.TEXT, Ui.regular());
            alignForLanguage(body);
            body.setPadding(0, Ui.dp(this, 6), 0, 0);
            right.addView(body);
        }

        detailStatusText = Ui.text(this, "", 16f, Ui.GOLD_LIGHT, Ui.medium());
        alignForLanguage(detailStatusText);
        detailStatusText.setPadding(0, Ui.dp(this, 18), 0, 0);
        detailStatusText.setVisibility(View.GONE);
        right.addView(detailStatusText);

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

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.topMargin = Ui.dp(this, 28);
        actions.setLayoutParams(actionsLp);

        DownloadQueue.Item qItem = downloadQueue.find(entry.id);
        boolean busyThis = (busyEntry != null && busyEntry.id.equals(entry.id))
                || (qItem != null && qItem.isActive());
        boolean queuedThis = qItem != null && qItem.state == DownloadQueue.QUEUED;
        boolean failedThis = qItem != null && qItem.state == DownloadQueue.FAILED;

        String primaryLabel = state == STATE_OPEN ? strings.open
                : state == STATE_UPDATE ? strings.update : strings.install;
        if (busyThis) {
            primaryLabel = phaseLabel();
        } else if (queuedThis) {
            primaryLabel = strings.queueQueued;
        } else if (failedThis) {
            primaryLabel = strings.retryDownload;
        }
        final Button primary = Ui.button(this, primaryLabel, true);
        primary.setEnabled(!busyThis && !queuedThis);
        primary.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (failedThis) {
                    downloadQueue.retry(entry.id);
                    pumpQueue();
                    showDetails(entry);
                } else {
                    primaryAction(entry);
                }
            }
        });
        actions.addView(primary);

        detailCancelButton = null;
        if ((busyThis && phase == PHASE_DOWNLOADING) || queuedThis) {
            detailCancelButton = Ui.button(this, strings.cancel, false);
            LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cancelLp.leftMargin = Ui.dp(this, 16);
            detailCancelButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelQueueItem(entry.id);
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

        Button versionsButton = Ui.button(this, strings.versions, false);
        LinearLayout.LayoutParams versionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        versionsLp.topMargin = Ui.dp(this, 16);
        versionsButton.setEnabled(!busyThis);
        versionsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showVersions(entry);
            }
        });
        right.addView(versionsButton, versionsLp);

        if (queuedThis) {
            setDetailStatus(strings.queueQueued, Ui.GOLD_LIGHT);
        } else if (failedThis) {
            setDetailStatus(strings.queueFailed, Ui.DANGER_TEXT);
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

    /** Changelog from catalog if present; else description when an update exists. */
    private String whatsNewText(AppEntry entry, int state) {
        String changelog = strings.changelog(entry);
        if (changelog.length() > 0) {
            return changelog;
        }
        if (state == STATE_UPDATE) {
            return strings.description(entry);
        }
        return "";
    }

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
            LinearLayout row = new Ui.FocusLayout(this);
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
                        Ui.UPDATE_FILL, Ui.BADGE_ON_UPDATE);
                LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                testLp.leftMargin = Ui.dp(this, 12);
                row.addView(test, testLp);
            }
            if (installedCode >= 0 && version.versionCode == installedCode) {
                TextView installed = Ui.badge(this, strings.installedVersionLabel,
                        Ui.GREEN, Ui.BADGE_ON_GREEN);
                LinearLayout.LayoutParams installedLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                installedLp.leftMargin = Ui.dp(this, 12);
                row.addView(installed, installedLp);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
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

    private void showQueue() {
        screen = SCREEN_QUEUE;
        LinearLayout root = rootLayout();
        root.addView(buildHeader(true));

        TextView title = Ui.text(this, strings.queueTitle, 28f, Ui.TEXT, Ui.bold());
        alignForLanguage(title);
        title.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
        root.addView(title);

        List<DownloadQueue.Item> items = downloadQueue.snapshot();
        if (items.isEmpty()) {
            root.addView(emptyCenter(strings.queueEmpty, false),
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            Button back = Ui.button(this, strings.back, false);
            back.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showGrid(); }
            });
            root.addView(back);
            root.addView(buildFooter());
            setContentView(root);
            requestFocusLater(back);
            return;
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        View first = null;
        for (final DownloadQueue.Item item : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 14));
            row.setBackground(Ui.focusableBackground(this, Ui.CARD, Ui.CARD_FOCUSED, 14f));
            Ui.makeFocusable(row);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = Ui.dp(this, 10);
            row.setLayoutParams(rowLp);

            TextView name = Ui.text(this, strings.appName(item.entry), 20f, Ui.TEXT, Ui.medium());
            alignForLanguage(name);
            row.addView(name);
            TextView state = Ui.text(this, queueStateLabel(item), 16f, Ui.GOLD_LIGHT, Ui.regular());
            alignForLanguage(state);
            row.addView(state);
            if (item.state == DownloadQueue.DOWNLOADING) {
                queueProgressText = state;
                queueProgressEntryId = item.entry.id;
            }

            if (item.state == DownloadQueue.DOWNLOADING) {
                ProgressBar bar = new ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                bar.setProgress(item.percent());
                bar.setProgressTintList(ColorStateList.valueOf(Ui.GOLD));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 10));
                blp.topMargin = Ui.dp(this, 8);
                row.addView(bar, blp);
                queueProgressBar = bar;
            }

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            // Installing has already handed the APK to PackageInstaller.
            // Cancel stays available through download and SHA-256 verification.
            if (!item.isFinished() && item.state != DownloadQueue.INSTALLING) {
                Button cancel = Ui.button(this, strings.cancel, false);
                cancel.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        cancelQueueItem(item.entry.id);
                        showQueue();
                    }
                });
                actions.addView(cancel);
            }
            if (item.state == DownloadQueue.FAILED) {
                Button retry = Ui.button(this, strings.retryDownload, true);
                retry.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        downloadQueue.retry(item.entry.id);
                        pumpQueue();
                        showQueue();
                    }
                });
                actions.addView(retry);
            }
            if (actions.getChildCount() > 0) {
                row.addView(actions);
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    showDetails(baseEntry(item.entry));
                }
            });
            list.addView(row);
            if (first == null) {
                first = row;
            }
        }
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout footerActions = new LinearLayout(this);
        footerActions.setOrientation(LinearLayout.HORIZONTAL);
        Button clear = Ui.button(this, strings.clearFinished, false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                downloadQueue.clearFinished();
                showQueue();
            }
        });
        footerActions.addView(clear);
        Button back = Ui.button(this, strings.back, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = Ui.dp(this, 12);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showGrid(); }
        });
        footerActions.addView(back, blp);
        root.addView(footerActions);
        root.addView(buildFooter());
        setContentView(root);
        requestFocusLater(first);
    }

    private String queueStateLabel(DownloadQueue.Item item) {
        if (item.state == DownloadQueue.QUEUED) {
            return strings.queueQueued;
        }
        if (item.state == DownloadQueue.DOWNLOADING) {
            return strings.downloading + "  " + item.percent() + "%";
        }
        if (item.state == DownloadQueue.VERIFYING) {
            return strings.verifying;
        }
        if (item.state == DownloadQueue.INSTALLING) {
            return strings.installing;
        }
        if (item.state == DownloadQueue.DONE) {
            return strings.queueDone;
        }
        if (item.state == DownloadQueue.FAILED) {
            return strings.queueFailed;
        }
        return strings.downloadCancelled;
    }

    private void showSettings() {
        screen = SCREEN_SETTINGS;
        LinearLayout root = rootLayout();
        root.addView(buildHeader(false));

        TextView title = Ui.text(this, strings.settings, 28f, Ui.TEXT, Ui.bold());
        alignForLanguage(title);
        title.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 12));
        root.addView(title);

        // Keep language, every theme, and Back on one 1080p screen. A single
        // vertical stack clipped High Contrast, Ocean, and Back below the fold.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        list.setGravity(strings.arabic ? Gravity.RIGHT : Gravity.LEFT);

        TextView lang = Ui.text(this, strings.languageLabel, 18f, Ui.TEXT_MUTED, Ui.medium());
        alignForLanguage(lang);
        list.addView(lang, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Button langBtn = Ui.button(this, strings.languageToggle, true);
        langBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleLanguage(); }
        });
        LinearLayout.LayoutParams langLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        langLp.topMargin = Ui.dp(this, 8);
        langLp.bottomMargin = Ui.dp(this, 16);
        list.addView(langBtn, langLp);

        TextView theme = Ui.text(this, strings.themeLabel, 18f, Ui.TEXT_MUTED, Ui.medium());
        alignForLanguage(theme);
        list.addView(theme, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        GridLayout themes = new GridLayout(this);
        themes.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        themes.setColumnCount(3);
        themes.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        String[] ids = Ui.themeIds();
        View first = langBtn;
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            boolean selected = id.equals(Ui.currentTheme());
            Button b = Ui.button(this, strings.themeName(id), selected);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.setMargins(0, Ui.dp(this, 10), Ui.dp(this, 12), 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { applyTheme(id); }
            });
            themes.addView(b);
            if (selected) {
                first = b;
            }
        }
        // GridLayout fills MATCH_PARENT and packs buttons from the left, so
        // Arabic labels on the right would sit apart from the theme chips.
        // WRAP_CONTENT lets the parent RIGHT gravity keep the grid with them.
        LinearLayout.LayoutParams themesLp = new LinearLayout.LayoutParams(
                strings.arabic ? ViewGroup.LayoutParams.WRAP_CONTENT
                        : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        themesLp.gravity = strings.arabic ? Gravity.RIGHT : Gravity.LEFT;
        list.addView(themes, themesLp);

        Button back = Ui.button(this, strings.back, false);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.topMargin = Ui.dp(this, 18);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showGrid(); }
        });
        list.addView(back, backLp);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(buildFooter());
        setContentView(root);
        requestFocusLater(first);
    }

    // ------------------------------------------------------ installed states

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
        }
        return String.valueOf(installedCode);
    }

    private int stateFor(AppEntry entry) {
        long installed = installedVersionCode(entry.packageName);
        if (installed < 0) {
            return STATE_INSTALL;
        }
        if (UpdateCheck.updateAvailable(entry.versionCode, installed)) {
            return STATE_UPDATE;
        }
        return STATE_OPEN;
    }

    // -------------------------------------------------------------- actions

    private void primaryAction(AppEntry entry) {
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
        enqueueAndPump(entry);
    }

    private void updateAll() {
        List<AppEntry> updates = CatalogQuery.updatesForQueue(
                catalog, installedLookup, getPackageName());
        if (updates.isEmpty()) {
            Toast.makeText(this, strings.updatesEmpty, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Installer.canInstall(this)) {
            startInstallFlow(updates.get(0));
            return;
        }
        for (int i = 0; i < updates.size(); i++) {
            downloadQueue.enqueue(updates.get(i));
        }
        pumpQueue();
        showQueue();
    }

    private void enqueueAndPump(AppEntry entry) {
        DownloadQueue.Item existing = downloadQueue.findOpen(entry.id);
        if (existing != null) {
            Toast.makeText(this, strings.alreadyDownloading, Toast.LENGTH_SHORT).show();
            rebuildCurrent();
            return;
        }
        downloadQueue.enqueue(entry);
        if (downloadQueue.active() != null) {
            Toast.makeText(this, strings.queuedToast, Toast.LENGTH_SHORT).show();
        }
        pumpQueue();
        rebuildCurrent();
    }

    private void pumpQueue() {
        if (busyEntry != null) {
            return;
        }
        DownloadQueue.Item next = downloadQueue.startNext();
        if (next != null) {
            startDownload(next.entry);
        }
    }

    private void cancelQueueItem(String entryId) {
        DownloadQueue.Item item = downloadQueue.findOpen(entryId);
        if (item == null) {
            return;
        }
        if (item.isActive() && downloader != null && busyEntry != null
                && busyEntry.id.equals(entryId)) {
            downloader.cancel();
        } else {
            downloadQueue.cancel(entryId);
            rebuildCurrent();
        }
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
            } catch (RuntimeException ignored) {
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
        busyEntry = entry;
        phase = PHASE_DOWNLOADING;
        progressDone = 0;
        progressTotal = entry.sizeBytes;
        downloader = new ApkDownloader();
        downloadQueue.mark(entry.id, DownloadQueue.DOWNLOADING, null);
        final ApkDownloader activeDownloader = downloader;

        if (currentEntry != null && currentEntry.id.equals(entry.id)
                && (screen == SCREEN_DETAILS || screen == SCREEN_VERSIONS)) {
            showDetails(baseEntry(entry));
        } else if (screen == SCREEN_QUEUE) {
            showQueue();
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
                                downloadQueue.progress(entry.id, downloaded, total);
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
                                downloadQueue.mark(entry.id, DownloadQueue.VERIFYING, null);
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshBusyUi(entry);
                                    }
                                });
                            }

                            @Override
                            public void onSuccess(final File apkFile) {
                                phase = PHASE_INSTALLING;
                                downloadQueue.mark(entry.id, DownloadQueue.INSTALLING, null);
                                runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshBusyUi(entry);
                                    }
                                });
                                try {
                                    Installer.installApk(getApplicationContext(),
                                            apkFile, entry.packageName);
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
                                        downloadQueue.cancel(entry.id);
                                        clearBusy();
                                        Toast.makeText(MainActivity.this,
                                                strings.downloadCancelled,
                                                Toast.LENGTH_SHORT).show();
                                        pumpQueue();
                                        rebuildCurrent();
                                    }
                                });
                            }
                        });
            }
        }, "apk-download").start();
    }

    private void refreshBusyUi(AppEntry entry) {
        if (screen == SCREEN_DETAILS && currentEntry != null
                && currentEntry.id.equals(entry.id)) {
            showDetails(baseEntry(entry));
        } else if (screen == SCREEN_GRID) {
            showGrid();
        } else if (screen == SCREEN_QUEUE) {
            showQueue();
        }
    }

    private void updateProgressUi() {
        if (screen == SCREEN_QUEUE && queueProgressBar != null && queueProgressText != null
                && busyEntry != null && busyEntry.id.equals(queueProgressEntryId)
                && phase == PHASE_DOWNLOADING) {
            int percent = progressTotal > 0
                    ? (int) Math.min(100, progressDone * 100 / progressTotal) : 0;
            queueProgressBar.setProgress(percent);
            queueProgressText.setText(strings.downloading + "  " + percent + "%");
            return;
        }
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
        downloadQueue.mark(entry.id, DownloadQueue.FAILED, errorCode);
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
        pumpQueue();
        rebuildCurrent();
        showMessageDialog(strings.appName(entry), message);
    }

    private void onInstallStartFailed(final AppEntry entry, final IOException cause) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                downloadQueue.mark(entry.id, DownloadQueue.FAILED, "install");
                clearBusy();
                pumpQueue();
                rebuildCurrent();
                String message = strings.errorInstallFailed;
                if (cause.getMessage() != null && cause.getMessage().length() > 0) {
                    message += " (" + cause.getMessage() + ")";
                }
                showMessageDialog(strings.appName(entry), message);
            }
        });
    }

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
                if (finished != null) {
                    downloadQueue.mark(finished.id,
                            status == PackageInstaller.STATUS_SUCCESS
                                    ? DownloadQueue.DONE : DownloadQueue.FAILED,
                            message);
                }
                clearBusy();
                pumpQueue();
                if (status == PackageInstaller.STATUS_SUCCESS) {
                    Toast.makeText(MainActivity.this, strings.installSuccess,
                            Toast.LENGTH_LONG).show();
                    rebuildCurrent();
                } else {
                    rebuildCurrent();
                    String text = strings.errorInstallFailed;
                    if (finished != null
                            && finished.versionCode < installedVersionCode(
                                    finished.packageName)) {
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
