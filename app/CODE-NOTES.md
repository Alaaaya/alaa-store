# Alaa Store — code notes

Android TV APK store. Pure Java, zero AndroidX, zero third-party dependencies,
fully programmatic UI (no layout XML). Package `com.alaa.store`,
versionCode 1, versionName `1.0.0`, minSdk 21, targetSdk/compileSdk 34.
Catalog: `https://alaa-mirsa.duckdns.org/alaa-store/catalog.json`
(constant `MainActivity.CATALOG_URL`).

## File map

```
app/
  AndroidManifest.xml            Leanback + normal launcher, banner/icon refs,
                                 permissions (QUERY_ALL_PACKAGES justified inline)
  CODE-NOTES.md                  this file
  res/values/strings.xml         only app_name = "Alaa Store"
  assets/fonts/                  Tajawal-Regular.ttf / Tajawal-Medium.ttf /
                                 Tajawal-Bold.ttf go here (loaded at runtime,
                                 system-font fallback if missing)
  src/com/alaa/store/
    MainActivity.java            single activity: loading/error/grid/details,
                                 language toggle, catalog fetch+cache,
                                 install-state detection, download/install flow
    AppEntry.java                catalog model + org.json parsing of the
                                 documented schema; self-entry detection
    Strings.java                 all UI strings, Arabic (default) + English
    Ui.java                      palette (#0B0B0D/#17171B/#D4AF37), Tajawal
                                 cache, dp helper, gold focus-frame drawables,
                                 button/badge factories
    Net.java                     HttpURLConnection GET with manual redirect
                                 following (incl. http->https), size caps
    IconLoader.java              icon download, LruCache memory cache +
                                 internal-storage disk cache, downsampled decode
    ApkDownloader.java           APK download to cache dir with progress +
                                 cancel, free-space precheck, SHA-256 verify
                                 (mismatch or missing sha256 = delete + error)
    CatalogCache.java            atomic catalog cache write/read; corrupt
                                 files ignored
    HashUtil.java                SHA-256 helpers; empty catalog sha256 rejected
    Installer.java               PackageInstaller session install;
                                 canRequestPackageInstalls guard (API 26+)
    InstallReceiver.java         session result receiver: launches the system
                                 confirmation intent, forwards success/failure
                                 to MainActivity (toast if UI is gone)
```

No `R` references anywhere in Java — resources are referenced only from the
manifest, so `javac` needs no generated `R.java`.

## How the build script should compile

Inputs the build script provides:

- `res/mipmap-*/ic_launcher.png` and `res/drawable/banner.png`
  (referenced by the manifest; not part of this source drop)
- `assets/fonts/Tajawal-{Regular,Medium,Bold}.ttf`
- `android.jar` from platform API 34

Manual pipeline (aapt2 + javac + d8), sketch:

```sh
# 1. Compile resources (strings.xml + icon/banner PNGs)
aapt2 compile --dir app/res -o build/res.zip

# 2. Link: manifest + resources + assets -> base APK (no R.java needed,
#    but --java is harmless if the script wants it)
aapt2 link -o build/base.apk \
  -I "$ANDROID_JAR" \
  --manifest app/AndroidManifest.xml \
  -A app/assets \
  --min-sdk-version 21 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0 \
  build/res.zip

# 3. Compile Java 8 sources against android.jar only
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d build/classes $(find app/src -name '*.java')

# 4. Dex
d8 --lib "$ANDROID_JAR" --min-api 21 \
  --output build/dex $(find build/classes -name '*.class')

# 5. Add classes.dex to the APK, zipalign, sign (build script's job)
```

Notes:

- Source dir: `app/src` (package path `com/alaa/store`). Assets dir:
  `app/assets` (fonts under `app/assets/fonts/`). Manifest:
  `app/AndroidManifest.xml`.
- Language level is Java 8 (anonymous classes, no records/var/text blocks);
  lambdas would also be fine with d8 but none are used.
- API guards in code: `canRequestPackageInstalls` + unknown-sources settings
  intent (26+), `getLongVersionCode` (28+, falls back to `versionCode`),
  `PendingIntent.FLAG_MUTABLE` (31+). Everything else is API 21-safe
  (`getLeanbackLaunchIntentForPackage`, PackageInstaller, tint lists).
- Runtime behavior worth knowing:
  - Layout is always LTR; Arabic text right-aligns inside its views.
  - Last good catalog is cached atomically in internal storage. On startup
    the cached copy is shown while a fetch runs; if the fetch fails the
    cache stays, with an "offline / cached at <time>" notice + Retry.
    Corrupt cache files are ignored.
  - Self-update: the `self: true` entry is pinned first with a badge and
    uses the same download -> SHA-256 -> PackageInstaller path. Installing
    over itself may kill the process; the new version shows on relaunch.
  - Unknown-sources: if installs are not allowed, a dialog sends the user
    to `ACTION_MANAGE_UNKNOWN_APP_SOURCES` for this package and the install
    resumes automatically when they return with permission granted.
