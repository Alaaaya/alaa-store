#!/usr/bin/env python3
"""Generate emulator-test catalogs in ci/serve/ from the APKs built there.

Run after ci/build-test-apks.sh. Writes:
  catalog.json            phase 1: store self v1 + testapp v1 (correct SHA)
  catalog-phase2.json     store self v1 + testapp v2  -> update detection
  catalog-badsha.json     store self v1 + testapp v3 entry pointing at the
                          v2 APK but with an all-zeros SHA-256 -> the store
                          must refuse to install it (hash-mismatch dialog)
  catalog-selfupdate.json store self v2 (correct SHA) + testapp v2
                          -> self-update of the store itself

The emulator reaches the runner's HTTP server as 10.0.2.2, so every
apkUrl/iconUrl is http://10.0.2.2:8765/... (override with CATALOG_BASE).
Schema matches AppEntry.parseCatalog: {"version": 1, "apps": [ {...} ]}.

Usage: python3 ci/make-test-catalogs.py [serve-dir]   (default: ci/serve)
"""
import hashlib
import json
import os
import sys

BASE = os.environ.get("CATALOG_BASE", "http://10.0.2.2:8765").rstrip("/")
ZERO_SHA = "0" * 64


def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def entry(serve, apk, *, app_id, name_ar, name_en, package, version_name,
          version_code, desc_ar, desc_en, self_=False, sha_override=None):
    path = os.path.join(serve, apk)
    if not os.path.isfile(path):
        sys.exit("missing APK: %s (run ci/build-test-apks.sh first)" % path)
    return {
        "id": app_id,
        "nameAr": name_ar,
        "nameEn": name_en,
        "packageName": package,
        "versionName": version_name,
        "versionCode": version_code,
        "sizeBytes": os.path.getsize(path),
        "descriptionAr": desc_ar,
        "descriptionEn": desc_en,
        "iconUrl": BASE + "/store-icon.png",
        "apkUrl": BASE + "/" + apk,
        "sha256": sha_override if sha_override is not None else sha256_of(path),
        "self": self_,
    }


def store_entry(serve, version):
    # version: 1 -> AlaaStore-v1.apk / 1.0.0, 2 -> AlaaStore-v2.apk / 1.0.1
    return entry(
        serve, "AlaaStore-v%d.apk" % version,
        app_id="alaa-store", name_ar="متجر علاء", name_en="Alaa Store",
        package="com.alaa.store",
        version_name="1.0.0" if version == 1 else "1.0.1",
        version_code=version,
        desc_ar="متجر علاء نفسه — تحديث ذاتي للاختبار.",
        desc_en="Alaa Store itself — self-update test entry.",
        self_=True,
    )


def testapp_entry(serve, version, sha_override=None, apk_version=None):
    # version is the catalog versionCode; apk_version is the file served
    # (bad-sha phase advertises v3 but serves the v2 file with a zero SHA).
    return entry(
        serve, "TestApp-v%d.apk" % (apk_version or version),
        app_id="alaa-testapp", name_ar="تطبيق الاختبار", name_en="Alaa Test App",
        package="com.alaa.testapp",
        version_name="%d.0" % version,
        version_code=version,
        desc_ar="تطبيق وهمي لاختبار التثبيت والتحديث على المحاكي.",
        desc_en="Dummy app for emulator install/update tests.",
        sha_override=sha_override,
    )


def write_catalog(serve, filename, apps):
    path = os.path.join(serve, filename)
    with open(path, "w", encoding="utf-8") as f:
        json.dump({"version": 1, "apps": apps}, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("wrote %s (%s)" % (path, ", ".join(
        "%s vc=%d sha=%s..." % (a["id"], a["versionCode"], a["sha256"][:12])
        for a in apps)))


def main():
    serve = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
        os.path.dirname(os.path.abspath(__file__)), "serve")
    if not os.path.isdir(serve):
        sys.exit("serve dir not found: %s (run ci/build-test-apks.sh first)" % serve)

    write_catalog(serve, "catalog.json",
                  [store_entry(serve, 1), testapp_entry(serve, 1)])
    write_catalog(serve, "catalog-phase2.json",
                  [store_entry(serve, 1), testapp_entry(serve, 2)])
    write_catalog(serve, "catalog-badsha.json",
                  [store_entry(serve, 1),
                   testapp_entry(serve, 3, sha_override=ZERO_SHA, apk_version=2)])
    write_catalog(serve, "catalog-selfupdate.json",
                  [store_entry(serve, 2), testapp_entry(serve, 2)])


if __name__ == "__main__":
    main()
