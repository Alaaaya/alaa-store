package com.alaa.store;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * One app in the remote catalog.
 *
 * Catalog schema (exactly as served by the backend):
 * {
 *   "version": 1,
 *   "apps": [{
 *     "id": "universe8k",
 *     "nameAr": "...", "nameEn": "Universe8k",
 *     "packageName": "com.example.app",
 *     "versionName": "91", "versionCode": 91,
 *     "sizeBytes": 67172527,
 *     "descriptionAr": "...", "descriptionEn": "...",
 *     "iconUrl": "https://.../icons/universe8k.png",
 *     "apkUrl": "https://...",
 *     "sha256": "hex",
 *     "self": false
 *   }]
 * }
 *
 * "self": true marks the store's own entry (self-update).
 *
 * Optional "versions" array (newest first in the UI regardless of file
 * order): [{versionName, versionCode, sizeBytes, apkUrl, sha256,
 * test?: bool, labelAr?, labelEn?}]. The main entry fields stay the
 * current/stable release; test builds live only in "versions".
 */
public final class AppEntry {

    public final String id;
    public final String nameAr;
    public final String nameEn;
    public final String packageName;
    public final String versionName;
    public final long versionCode;
    public final long sizeBytes;
    public final String descriptionAr;
    public final String descriptionEn;
    public final String iconUrl;
    public final String apkUrl;
    public final String sha256;
    public final boolean self;
    public final List<Version> versions;
    public final String category;
    public final String categoryAr;
    public final String categoryEn;
    public final String changelogAr;
    public final String changelogEn;

    /** One downloadable release of an app (from the "versions" array). */
    public static final class Version {
        public final String versionName;
        public final long versionCode;
        public final long sizeBytes;
        public final String apkUrl;
        public final String sha256;
        public final boolean test;
        public final String labelAr;
        public final String labelEn;
        public final String changelogAr;
        public final String changelogEn;

        public Version(String versionName, long versionCode, long sizeBytes,
                       String apkUrl, String sha256, boolean test,
                       String labelAr, String labelEn) {
            this(versionName, versionCode, sizeBytes, apkUrl, sha256, test,
                    labelAr, labelEn, "", "");
        }

        public Version(String versionName, long versionCode, long sizeBytes,
                       String apkUrl, String sha256, boolean test,
                       String labelAr, String labelEn,
                       String changelogAr, String changelogEn) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.sizeBytes = sizeBytes;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.test = test;
            this.labelAr = labelAr;
            this.labelEn = labelEn;
            this.changelogAr = changelogAr;
            this.changelogEn = changelogEn;
        }
    }

    public AppEntry(String id, String nameAr, String nameEn, String packageName,
                    String versionName, long versionCode, long sizeBytes,
                    String descriptionAr, String descriptionEn,
                    String iconUrl, String apkUrl, String sha256, boolean self) {
        this(id, nameAr, nameEn, packageName, versionName, versionCode, sizeBytes,
                descriptionAr, descriptionEn, iconUrl, apkUrl, sha256, self, null);
    }

    public AppEntry(String id, String nameAr, String nameEn, String packageName,
                    String versionName, long versionCode, long sizeBytes,
                    String descriptionAr, String descriptionEn,
                    String iconUrl, String apkUrl, String sha256, boolean self,
                    List<Version> versions) {
        this.id = id;
        this.nameAr = nameAr;
        this.nameEn = nameEn;
        this.packageName = packageName;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.sizeBytes = sizeBytes;
        this.descriptionAr = descriptionAr;
        this.descriptionEn = descriptionEn;
        this.iconUrl = iconUrl;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.self = self;
        this.versions = versions != null ? versions : new ArrayList<Version>();
        this.category = "";
        this.categoryAr = "";
        this.categoryEn = "";
        this.changelogAr = "";
        this.changelogEn = "";
    }

    public AppEntry(String id, String nameAr, String nameEn, String packageName,
                    String versionName, long versionCode, long sizeBytes,
                    String descriptionAr, String descriptionEn,
                    String iconUrl, String apkUrl, String sha256, boolean self,
                    List<Version> versions, String category, String categoryAr,
                    String categoryEn, String changelogAr, String changelogEn) {
        this.id = id;
        this.nameAr = nameAr;
        this.nameEn = nameEn;
        this.packageName = packageName;
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.sizeBytes = sizeBytes;
        this.descriptionAr = descriptionAr;
        this.descriptionEn = descriptionEn;
        this.iconUrl = iconUrl;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.self = self;
        this.versions = versions != null ? versions : new ArrayList<Version>();
        this.category = category != null ? category : "";
        this.categoryAr = categoryAr != null ? categoryAr : "";
        this.categoryEn = categoryEn != null ? categoryEn : "";
        this.changelogAr = changelogAr != null ? changelogAr : "";
        this.changelogEn = changelogEn != null ? changelogEn : "";
    }

    /**
     * All downloadable versions, newest (highest versionCode) first.
     * Falls back to the main entry as the single version when the catalog
     * has no "versions" array for this app.
     */
    public List<Version> versionsNewestFirst() {
        List<Version> list = new ArrayList<Version>(versions);
        if (list.isEmpty()) {
            list.add(new Version(versionName, versionCode, sizeBytes,
                    apkUrl, sha256, false, "", ""));
        }
        Collections.sort(list, new Comparator<Version>() {
            @Override
            public int compare(Version a, Version b) {
                if (a.versionCode != b.versionCode) {
                    return a.versionCode > b.versionCode ? -1 : 1;
                }
                return 0;
            }
        });
        return list;
    }

    /** Copy of this entry pointing at one specific version's APK. */
    public AppEntry withVersion(Version v) {
        return new AppEntry(id, nameAr, nameEn, packageName,
                v.versionName, v.versionCode, v.sizeBytes,
                descriptionAr, descriptionEn, iconUrl, v.apkUrl, v.sha256,
                self, versions, category, categoryAr, categoryEn,
                changelogAr, changelogEn);
    }

    /** True for the store's own catalog entry (flag or matching package). */
    public boolean isSelf(String ownPackageName) {
        return self || (packageName != null && packageName.equals(ownPackageName));
    }

    /** Filesystem-safe name derived from the catalog id, for cache files. */
    public String safeId() {
        String base = (id == null || id.length() == 0) ? "app" : id;
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /**
     * Parses the catalog JSON. Entries missing the essentials (id, packageName,
     * apkUrl) are skipped rather than failing the whole catalog, so one bad
     * entry on the server cannot blank the store.
     */
    public static List<AppEntry> parseCatalog(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONArray apps = root.optJSONArray("apps");
        List<AppEntry> result = new ArrayList<AppEntry>();
        if (apps == null) {
            return result;
        }
        for (int i = 0; i < apps.length(); i++) {
            JSONObject o = apps.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String id = trim(o.optString("id", ""));
            String pkg = trim(o.optString("packageName", ""));
            String apkUrl = trim(o.optString("apkUrl", ""));
            if (id.length() == 0 || pkg.length() == 0 || apkUrl.length() == 0) {
                continue;
            }
            result.add(new AppEntry(
                    id,
                    trim(o.optString("nameAr", "")),
                    trim(o.optString("nameEn", "")),
                    pkg,
                    trim(o.optString("versionName", "")),
                    o.optLong("versionCode", 0L),
                    o.optLong("sizeBytes", 0L),
                    trim(o.optString("descriptionAr", "")),
                    trim(o.optString("descriptionEn", "")),
                    trim(o.optString("iconUrl", "")),
                    apkUrl,
                    trim(o.optString("sha256", "")).toLowerCase(java.util.Locale.US),
                    o.optBoolean("self", false),
                    parseVersions(o.optJSONArray("versions")),
                    trim(o.optString("category", "")),
                    trim(o.optString("categoryAr", "")),
                    trim(o.optString("categoryEn", "")),
                    trim(o.optString("changelogAr", "")),
                    trim(o.optString("changelogEn", ""))));
        }
        return result;
    }

    /** Parses the optional "versions" array; bad rows are skipped. */
    private static List<Version> parseVersions(JSONArray arr) {
        List<Version> list = new ArrayList<Version>();
        if (arr == null) {
            return list;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject v = arr.optJSONObject(i);
            if (v == null) {
                continue;
            }
            String url = trim(v.optString("apkUrl", ""));
            if (url.length() == 0) {
                continue;
            }
            list.add(new Version(
                    trim(v.optString("versionName", "")),
                    v.optLong("versionCode", 0L),
                    v.optLong("sizeBytes", 0L),
                    url,
                    trim(v.optString("sha256", "")).toLowerCase(java.util.Locale.US),
                    v.optBoolean("test", false),
                    trim(v.optString("labelAr", "")),
                    trim(v.optString("labelEn", "")),
                    trim(v.optString("changelogAr", "")),
                    trim(v.optString("changelogEn", ""))));
        }
        return list;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
