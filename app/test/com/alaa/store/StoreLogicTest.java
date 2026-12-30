package com.alaa.store;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JVM unit tests for queue, search/filter, and update detection.
 * No Android runtime required.
 */
public final class StoreLogicTest {

    private static int fails;

    public static void main(String[] args) {
        testUpdateDetection();
        testSearch();
        testCategories();
        testTabsAndSort();
        testUpdateAllOrder();
        testQueueFifoAndMaxOne();
        testQueueCancelRetry();
        fails += ThemeContrastTest.run();
        if (fails > 0) {
            System.err.println("FAILED: " + fails);
            System.exit(1);
        }
        System.out.println("ALL PASSED");
    }

    private static void testUpdateDetection() {
        check("not installed is not an update",
                !UpdateCheck.updateAvailable(5, -1));
        check("same version is not an update",
                !UpdateCheck.updateAvailable(5, 5));
        check("older catalog is not an update",
                !UpdateCheck.updateAvailable(4, 5));
        check("newer catalog is an update",
                UpdateCheck.updateAvailable(6, 5));
        check("installed helper", UpdateCheck.isInstalled(0) && !UpdateCheck.isInstalled(-1));
    }

    private static void testSearch() {
        AppEntry player = entry("universe8k", "يونيفرس", "Universe8k",
                "IPTV player for TV", "مشغّل IPTV", false);
        check("search by English name", CatalogQuery.matchesSearch(player, "universe"));
        check("search by Arabic name", CatalogQuery.matchesSearch(player, "يونيفرس"));
        check("search by description", CatalogQuery.matchesSearch(player, "iptv"));
        check("search miss", !CatalogQuery.matchesSearch(player, "homescreen"));
        check("empty query matches", CatalogQuery.matchesSearch(player, "  "));
    }

    private static void testCategories() {
        AppEntry store = entry("alaa-store", "متجر علاء", "Alaa Store",
                "store", "متجر", true);
        AppEntry player = entry("universe8k", "AlaaUniverse8k", "AlaaUniverse8k",
                "IPTV player for Android TV", "مشغّل IPTV", false);
        AppEntry launcher = entry("homescreen", "HomeScreen", "HomeScreen",
                "Alternative home screen / launcher", "شاشة رئيسية", false);
        AppEntry other = entry("alaa-hot-tv", "Alaa Hot tv", "Alaa Hot tv",
                "Alaa's TV app", "تطبيق تلفزيون", false);
        check("self is store", CatalogQuery.CAT_STORE.equals(CatalogQuery.categoryId(store)));
        check("player derived", CatalogQuery.CAT_PLAYERS.equals(CatalogQuery.categoryId(player)));
        check("launcher derived", CatalogQuery.CAT_LAUNCHERS.equals(CatalogQuery.categoryId(launcher)));
        check("other derived", CatalogQuery.CAT_OTHER.equals(CatalogQuery.categoryId(other)));

        AppEntry tagged = new AppEntry("x", "س", "X", "pkg.x", "1", 1, 10,
                "d", "d", "", "https://example/x.apk", "", false, null,
                "media", "وسائط", "Media", "", "");
        check("explicit category wins", "media".equals(CatalogQuery.categoryId(tagged)));
    }

    private static void testTabsAndSort() {
        List<AppEntry> catalog = new ArrayList<AppEntry>();
        catalog.add(entry("a", "أ", "Alpha", "one", "واحد", false, 2, 30));
        catalog.add(entry("b", "ب", "Beta", "two", "اثنان", false, 5, 10));
        catalog.add(entry("c", "ج", "Gamma", "three", "ثلاثة", false, 1, 20));
        final Map<String, Long> installed = new HashMap<String, Long>();
        installed.put("pkg.a", 1L);
        installed.put("pkg.b", 5L);
        CatalogQuery.InstalledLookup lookup = new CatalogQuery.InstalledLookup() {
            @Override
            public long installedVersionCode(String packageName) {
                Long v = installed.get(packageName);
                return v == null ? -1L : v.longValue();
            }
        };
        List<AppEntry> updates = CatalogQuery.filter(
                catalog, "", CatalogQuery.TAB_UPDATES, CatalogQuery.CAT_ALL, lookup);
        check("updates tab count", updates.size() == 1 && "a".equals(updates.get(0).id));
        check("updateCount", CatalogQuery.updateCount(catalog, lookup) == 1);
        List<AppEntry> inst = CatalogQuery.filter(
                catalog, "", CatalogQuery.TAB_INSTALLED, CatalogQuery.CAT_ALL, lookup);
        check("installed tab", inst.size() == 2);

        List<AppEntry> byName = new ArrayList<AppEntry>(catalog);
        CatalogQuery.sort(byName, CatalogQuery.SORT_NAME, false);
        check("sort name", "a".equals(byName.get(0).id) && "c".equals(byName.get(2).id));
        List<AppEntry> byNew = new ArrayList<AppEntry>(catalog);
        CatalogQuery.sort(byNew, CatalogQuery.SORT_NEWEST, false);
        check("sort newest", "b".equals(byNew.get(0).id));
        List<AppEntry> bySize = new ArrayList<AppEntry>(catalog);
        CatalogQuery.sort(bySize, CatalogQuery.SORT_SIZE, false);
        check("sort size", "a".equals(bySize.get(0).id) && "b".equals(bySize.get(2).id));
    }

    private static void testUpdateAllOrder() {
        List<AppEntry> catalog = new ArrayList<AppEntry>();
        catalog.add(entry("alaa-store", "متجر", "Store", "s", "s", true, 3, 1));
        catalog.add(entry("app", "ت", "App", "p", "p", false, 4, 1));
        final Map<String, Long> installed = new HashMap<String, Long>();
        installed.put("pkg.alaa-store", 1L);
        installed.put("pkg.app", 1L);
        CatalogQuery.InstalledLookup lookup = new CatalogQuery.InstalledLookup() {
            @Override
            public long installedVersionCode(String packageName) {
                Long v = installed.get(packageName);
                return v == null ? -1L : v.longValue();
            }
        };
        List<AppEntry> q = CatalogQuery.updatesForQueue(catalog, lookup, "pkg.alaa-store");
        check("update all size", q.size() == 2);
        check("self update last", "app".equals(q.get(0).id) && "alaa-store".equals(q.get(1).id));
    }

    private static void testQueueFifoAndMaxOne() {
        DownloadQueue q = new DownloadQueue();
        AppEntry a = entry("a", "أ", "A", "d", "d", false);
        AppEntry b = entry("b", "ب", "B", "d", "d", false);
        AppEntry c = entry("c", "ج", "C", "d", "d", false);
        q.enqueue(a);
        q.enqueue(b);
        q.enqueue(c);
        q.enqueue(a); // duplicate open ignored
        check("open count 3", q.openCount() == 3);
        DownloadQueue.Item first = q.startNext();
        check("first is a", first != null && "a".equals(first.entry.id));
        check("max one active", q.startNext() == null);
        check("active is a", q.active() != null && "a".equals(q.active().entry.id));
        q.mark("a", DownloadQueue.DONE, null);
        DownloadQueue.Item second = q.startNext();
        check("fifo second is b", second != null && "b".equals(second.entry.id));
        q.progress("b", 50, 100);
        check("percent", q.find("b").percent() == 50);
    }

    private static void testQueueCancelRetry() {
        DownloadQueue q = new DownloadQueue();
        AppEntry a = entry("a", "أ", "A", "d", "d", false);
        q.enqueue(a);
        check("cancel queued", q.cancel("a"));
        check("cancelled finished", q.find("a").state == DownloadQueue.CANCELLED);
        q.enqueue(a);
        q.startNext();
        q.mark("a", DownloadQueue.FAILED, "network");
        check("retry failed", q.retry("a") != null);
        check("retried queued", q.find("a").state == DownloadQueue.QUEUED);
        DownloadQueue.Item started = q.startNext();
        check("retry starts", started != null && started.state == DownloadQueue.DOWNLOADING);
    }

    private static AppEntry entry(String id, String ar, String en,
                                  String descEn, String descAr, boolean self) {
        return entry(id, ar, en, descEn, descAr, self, 1, 10);
    }

    private static AppEntry entry(String id, String ar, String en,
                                  String descEn, String descAr, boolean self,
                                  long versionCode, long size) {
        return new AppEntry(id, ar, en, "pkg." + id, String.valueOf(versionCode),
                versionCode, size, descAr, descEn, "",
                "https://example/" + id + ".apk", "00", self);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            System.out.println("PASS " + name);
        } else {
            fails++;
            System.out.println("FAIL " + name);
        }
    }
}
