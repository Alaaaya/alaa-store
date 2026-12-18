#!/usr/bin/env bash
# Alaa Store — manual build: aapt2 + javac + d8 + zipalign + apksigner
# No Gradle, no AndroidX, zero third-party runtime deps.
#
# Usage:
#   ./build.sh                     # release build v1 -> out/AlaaStore-1.0.0.apk
#   VERSION_CODE=2 VERSION_NAME=1.0.1 OUT=out/test.apk ./build.sh
#   CATALOG_URL=https://example.test/catalog.json ./build.sh   # test builds only
#
# Toolchain (pinned, installed under ~/workspace/.toolchain):
#   Temurin JDK 17 (adoptium), Android build-tools 34.0.0, platform android-34
set -euo pipefail
cd "$(dirname "$0")"

TC="${TOOLCHAIN:-$HOME/workspace/.toolchain}"
export JAVA_HOME="${JAVA_HOME:-$TC/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$(find "$TC" -maxdepth 3 -type d -path "*build-tools/[0-9]*" | sort -V | tail -1)"
ANDROID_JAR="$(find "$TC" -name android.jar -path "*android-34*" | head -1)"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0.0}"
OUT="${OUT:-out/AlaaStore-${VERSION_NAME}.apk}"
KEYSTORE="${KEYSTORE:-$HOME/workspace/.private/alaa-store/alaa-store.keystore}"
KEYPASS_FILE="${KEYPASS_FILE:-$HOME/workspace/.private/alaa-store/keystore-password.txt}"
KEY_ALIAS="${KEY_ALIAS:-alaa-store}"

echo "JAVA_HOME=$JAVA_HOME"
echo "build-tools=$BT android.jar=$ANDROID_JAR"
echo "versionCode=$VERSION_CODE versionName=$VERSION_NAME out=$OUT"

WORK=build/work
rm -rf "$WORK"; mkdir -p "$WORK/res/mipmap-mdpi" "$WORK/res/mipmap-hdpi" \
  "$WORK/res/mipmap-xhdpi" "$WORK/res/mipmap-xxhdpi" "$WORK/res/mipmap-xxxhdpi" \
  "$WORK/res/drawable-xhdpi" "$WORK/classes" "$WORK/src" "$(dirname "$OUT")"

# --- resources: app res (strings) + launcher icons + TV banner (PNGs in work/) ---
cp -r app/res/* "$WORK/res/"
cp work/icon-48.png  "$WORK/res/mipmap-mdpi/ic_launcher.png"
cp work/icon-72.png  "$WORK/res/mipmap-hdpi/ic_launcher.png"
cp work/icon-96.png  "$WORK/res/mipmap-xhdpi/ic_launcher.png"
cp work/icon-144.png "$WORK/res/mipmap-xxhdpi/ic_launcher.png"
cp work/icon-192.png "$WORK/res/mipmap-xxxhdpi/ic_launcher.png"
cp work/store-banner-320x180.png "$WORK/res/drawable-xhdpi/banner.png"

# --- sources (copy so test builds can patch catalog URL / version) ---
cp -r app/src/* "$WORK/src/"
if [ -n "${CATALOG_URL:-}" ]; then
  grep -rl 'https://alaa-mirsa.duckdns.org/alaa-store/catalog.json' "$WORK/src" \
    | xargs sed -i "s|https://alaa-mirsa.duckdns.org/alaa-store/catalog.json|${CATALOG_URL}|g"
  echo "catalog URL overridden for this build: $CATALOG_URL"
fi
sed -e "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VERSION_CODE\"/" \
    -e "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VERSION_NAME\"/" \
    app/AndroidManifest.xml > "$WORK/AndroidManifest.xml"
if [ -n "${CLEARTEST:-}" ]; then
  # CI test builds only: allow http://10.0.2.2 catalog on the emulator.
  sed -i 's/<application/<application android:usesCleartextTraffic="true"/' "$WORK/AndroidManifest.xml"
  echo "cleartext enabled (CI test build only)"
fi

# --- compile resources + link ---
"$BT/aapt2" compile --dir "$WORK/res" -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$WORK/AndroidManifest.xml" \
  -A app/assets \
  --min-sdk-version 21 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  "$WORK/res.zip"

# --- javac (Java 8 level) + d8 ---
find "$WORK/src" -name '*.java' > "$WORK/sources.txt"
"$JAVA_HOME/bin/javac" -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -d "$WORK/classes" @"$WORK/sources.txt" 2>&1 | grep -v 'bootstrap\|deprecat' || true
"$BT/d8" --release --min-api 21 --lib "$ANDROID_JAR" \
  --output "$WORK" $(find "$WORK/classes" -name '*.class')

# --- add dex, align, sign ---
cd "$WORK" && zip -q unsigned.apk classes.dex && cd - >/dev/null
"$BT/zipalign" -f -p 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
PW="$(cat "$KEYPASS_FILE")"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$PW" --key-pass "pass:$PW" \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT" "$WORK/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT" | head -5 || true
"$BT/aapt2" dump badging "$OUT" | head -8 || true
ls -la "$OUT"; sha256sum "$OUT"
