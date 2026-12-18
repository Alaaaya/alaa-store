#!/usr/bin/env bash
# CI-only: build store v1/v2 + testapp v1/v2 with a throwaway CI key,
# catalog URL pointing at the runner's local HTTP server (10.0.2.2 from emulator).
# The REAL release APK is built locally with ALAA's fixed key — never in CI.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/.toolchain/jdk-17.0.21.1+2}"
TC="${TOOLCHAIN:-$HOME/workspace/.toolchain}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$(find "$TC" -maxdepth 3 -type d -path "*build-tools/[0-9]*" | sort -V | tail -1)"
ANDROID_JAR="$(find "$TC" -name android.jar -path "*android-34*" | head -1)"
mkdir -p ci/out ci/serve
KS=ci/out/ci-test.keystore
if [ ! -f "$KS" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -alias ci -keyalg RSA -keysize 2048 \
    -validity 365 -storepass citestpass -keypass citestpass -dname "CN=CI Test" >/dev/null 2>&1
  printf 'citestpass' > ci/out/ci-pass.txt
fi

# Store v1 + v2 (cleartext patched in test manifest copy via env flag handled below)
CATALOG_URL="http://10.0.2.2:8765/catalog.json" VERSION_CODE=1 VERSION_NAME=1.0.0 \
  OUT=ci/serve/AlaaStore-v1.apk KEYSTORE="$PWD/$KS" KEYPASS_FILE="$PWD/ci/out/ci-pass.txt" KEY_ALIAS=ci \
  CLEARTEST=1 bash ./build.sh
CATALOG_URL="http://10.0.2.2:8765/catalog.json" VERSION_CODE=2 VERSION_NAME=1.0.1 \
  OUT=ci/serve/AlaaStore-v2.apk KEYSTORE="$PWD/$KS" KEYPASS_FILE="$PWD/ci/out/ci-pass.txt" KEY_ALIAS=ci \
  CLEARTEST=1 bash ./build.sh

build_testapp() { # $1=versionCode $2=versionName $3=out
  local W=ci/out/testapp-$1; rm -rf "$W"; mkdir -p "$W/classes" "$W/src/com/alaa/testapp"
  cp ci/testapp/src/com/alaa/testapp/MainActivity.java "$W/src/com/alaa/testapp/"
  sed "s/VERSION = \"1\"/VERSION = \"$1\"/" ci/testapp/src/com/alaa/testapp/BuildInfo.java > "$W/src/com/alaa/testapp/BuildInfo.java"
  sed -e "s/android:versionCode=\"1\"/android:versionCode=\"$1\"/" -e "s/android:versionName=\"1.0\"/android:versionName=\"$2\"/" \
    ci/testapp/AndroidManifest.xml > "$W/AndroidManifest.xml"
  "$BT/aapt2" link -o "$W/unsigned.apk" -I "$ANDROID_JAR" --manifest "$W/AndroidManifest.xml" \
    --min-sdk-version 21 --target-sdk-version 34 --version-code "$1" --version-name "$2"
  "$JAVA_HOME/bin/javac" -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d "$W/classes" \
    $(find "$W/src" -name '*.java') 2>/dev/null
  "$BT/d8" --release --min-api 21 --lib "$ANDROID_JAR" --output "$W" $(find "$W/classes" -name '*.class')
  (cd "$W" && zip -q unsigned.apk classes.dex)
  "$BT/zipalign" -f -p 4 "$W/unsigned.apk" "$W/aligned.apk"
  "$BT/apksigner" sign --ks "$KS" --ks-key-alias ci --ks-pass pass:citestpass --key-pass pass:citestpass \
    --out "$3" "$W/aligned.apk"
}
build_testapp 1 1.0 ci/serve/TestApp-v1.apk
build_testapp 2 2.0 ci/serve/TestApp-v2.apk
# store icon for catalog
cp work/icon-192.png ci/serve/store-icon.png 2>/dev/null || true
ls -la ci/serve; sha256sum ci/serve/*.apk
