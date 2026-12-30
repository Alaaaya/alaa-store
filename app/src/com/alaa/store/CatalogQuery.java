package com.alaa.store;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Search, category, tab filters and sorting for the catalog grid.
 * Category derivation uses only existing catalog text; no invented apps.
 */
public final class CatalogQuery {

    public static final String TAB_ALL = "all";
    public static final String TAB_UPDATES = "updates";
    public static final String TAB_INSTALLED = "installed";

    public static final String CAT_ALL = "all";
    public static final String CAT_STORE = "store";
    public static final String CAT_PLAYERS = "players";
    public static final String CAT_LAUNCHERS = "launchers";
    public static final String CAT_OTHER = "other";

    public static final String SORT_NAME = "name";
    public static final String SORT_NEWEST = "newest";
    public static final String SORT_SIZE = "size";

    public interface InstalledLookup {
        long installedVersionCode(String packageName);
    }

    private CatalogQuery() {
    }

    public static boolean matchesSearch(AppEntry entry, String query) {
        if (query == null) {
            return true;
        }
        String q = query.trim().toLowerCase(Locale.US);
        if (q.length() == 0) {
            return true;
        }
        return contains(entry.nameAr, q)
                || contains(entry.nameEn, q)
                || contains(entry.descriptionAr, q)
                || contains(entry.descriptionEn, q)
                || contains(entry.id, q);
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.US).contains(q);
    }

    /**
     * Catalog category if present; otherwise a derived group from existing
     * names/descriptions. Self entries are always Store.
     */
    public static String categoryId(AppEntry entry) {
        if (entry == null) {
            return CAT_OTHER;
        }
        if (entry.self) {
            return CAT_STORE;
        }
        String explicit = firstNonEmpty(entry.category, entry.categoryEn, entry.categoryAr);
        if (explicit.length() > 0) {
            return explicit.toLowerCase(Locale.US);
        }
        String blob = (safe(entry.nameEn) + " " + safe(entry.nameAr) + " "
                + safe(entry.descriptionEn) + " " + safe(entry.descriptionAr)
                + " " + safe(entry.id)).toLowerCase(Locale.US);
        if (containsAny(blob, "home screen", "homescreen", "launcher", "شاشة رئيسية")) {
            return CAT_LAUNCHERS;
        }
        if (containsAny(blob, "iptv", "player", "مشغل", "مشغّل", "airplay")) {
            return CAT_PLAYERS;
        }
        return CAT_OTHER;
    }

    public static String categoryLabel(AppEntry entry, boolean arabic) {
        if (arabic && entry.categoryAr.length() > 0) {
            return entry.categoryAr;
        }
        if (!arabic && entry.categoryEn.length() > 0) {
            return entry.categoryEn;
        }
        if (entry.category.length() > 0) {
            return entry.category;
        }
        return categoryId(entry);
    }

    public static List<String> categoryIds(List<AppEntry> catalog) {
        List<String> ids = new ArrayList<String>();
        ids.add(CAT_ALL);
        boolean store = false, players = false, launchers = false, other = false;
        List<String> extras = new ArrayList<String>();
        for (int i = 0; i < catalog.size(); i++) {
            String id = categoryId(catalog.get(i));
            if (CAT_STORE.equals(id)) store = true;
            else if (CAT_PLAYERS.equals(id)) players = true;
            else if (CAT_LAUNCHERS.equals(id)) launchers = true;
            else if (CAT_OTHER.equals(id)) other = true;
            else if (!extras.contains(id)) extras.add(id);
        }
        if (store) ids.add(CAT_STORE);
        if (players) ids.add(CAT_PLAYERS);
        if (launchers) ids.add(CAT_LAUNCHERS);
        if (other) ids.add(CAT_OTHER);
        ids.addAll(extras);
        return ids;
    }

    public static List<AppEntry> filter(List<AppEntry> catalog, String query, String tab,
                                        String category, InstalledLookup installed) {
        List<AppEntry> out = new ArrayList<AppEntry>();
        for (int i = 0; i < catalog.size(); i++) {
            AppEntry e = catalog.get(i);
            if (!matchesSearch(e, query)) {
                continue;
            }
            if (category != null && category.length() > 0 && !CAT_ALL.equals(category)
                    && !categoryId(e).equals(category)) {
                continue;
            }
            long installedCode = installed != null
                    ? installed.installedVersionCode(e.packageName) : -1L;
            if (TAB_UPDATES.equals(tab)
                    && !UpdateCheck.updateAvailable(e.versionCode, installedCode)) {
                continue;
            }
            if (TAB_INSTALLED.equals(tab) && !UpdateCheck.isInstalled(installedCode)) {
                continue;
            }
            out.add(e);
        }
        return out;
    }

    public static int updateCount(List<AppEntry> catalog, InstalledLookup installed) {
        int n = 0;
        for (int i = 0; i < catalog.size(); i++) {
            AppEntry e = catalog.get(i);
            long installedCode = installed.installedVersionCode(e.packageName);
            if (UpdateCheck.updateAvailable(e.versionCode, installedCode)) {
                n++;
            }
        }
        return n;
    }

    public static void sort(List<AppEntry> entries, final String sort, final boolean arabic) {
        Collections.sort(entries, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                if (SORT_NEWEST.equals(sort)) {
                    if (a.versionCode != b.versionCode) {
                        return a.versionCode > b.versionCode ? -1 : 1;
                    }
                } else if (SORT_SIZE.equals(sort)) {
                    if (a.sizeBytes != b.sizeBytes) {
                        return a.sizeBytes > b.sizeBytes ? -1 : 1;
                    }
                }
                String an = displayName(a, arabic).toLowerCase(Locale.US);
                String bn = displayName(b, arabic).toLowerCase(Locale.US);
                int byName = an.compareTo(bn);
                if (byName != 0) {
                    return byName;
                }
                return a.id.compareTo(b.id);
            }
        });
    }

    /** Updates to enqueue: non-self first, store self-update last. */
    public static List<AppEntry> updatesForQueue(List<AppEntry> catalog,
                                                 InstalledLookup installed,
                                                 String ownPackage) {
        List<AppEntry> others = new ArrayList<AppEntry>();
        List<AppEntry> self = new ArrayList<AppEntry>();
        for (int i = 0; i < catalog.size(); i++) {
            AppEntry e = catalog.get(i);
            long installedCode = installed.installedVersionCode(e.packageName);
            if (!UpdateCheck.updateAvailable(e.versionCode, installedCode)) {
                continue;
            }
            if (e.isSelf(ownPackage)) {
                self.add(e);
            } else {
                others.add(e);
            }
        }
        others.addAll(self);
        return others;
    }

    private static String displayName(AppEntry e, boolean arabic) {
        String primary = arabic ? e.nameAr : e.nameEn;
        String secondary = arabic ? e.nameEn : e.nameAr;
        if (primary != null && primary.length() > 0) return primary;
        if (secondary != null && secondary.length() > 0) return secondary;
        return e.id;
    }

    private static boolean containsAny(String blob, String... needles) {
        for (int i = 0; i < needles.length; i++) {
            if (blob.contains(needles[i])) {
                return true;
            }
        }
        return false;
    }

    private static String firstNonEmpty(String a, String b, String c) {
        if (a != null && a.trim().length() > 0) return a.trim();
        if (b != null && b.trim().length() > 0) return b.trim();
        if (c != null && c.trim().length() > 0) return c.trim();
        return "";
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
