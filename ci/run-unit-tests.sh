#!/usr/bin/env bash
# JVM unit tests for queue, search/filter, update detection, empty
# catalog SHA-256 rejection, and catalog cache read/write/corruption.
# Compiles the pure-logic classes plus StoreLogicTest against the JDK only.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=build/unit
rm -rf "$OUT"
mkdir -p "$OUT"
TC="${TOOLCHAIN:-$HOME/workspace/.toolchain}"
ANDROID_JAR="$(find "$TC" -name android.jar -path "*android-34*" | head -1)"
if [ -z "$ANDROID_JAR" ]; then
  ANDROID_JAR="$(find "$HOME/android-sdk" -name android.jar | head -1)"
fi
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d "$OUT" \
  app/src/com/alaa/store/AppEntry.java \
  app/src/com/alaa/store/UpdateCheck.java \
  app/src/com/alaa/store/CatalogQuery.java \
  app/src/com/alaa/store/DownloadQueue.java \
  app/src/com/alaa/store/Net.java \
  app/src/com/alaa/store/HashUtil.java \
  app/src/com/alaa/store/CatalogCache.java \
  app/test/com/alaa/store/StoreLogicTest.java
# android.jar is needed at runtime too because AppEntry references org.json.
java -cp "$OUT:$ANDROID_JAR" com.alaa.store.StoreLogicTest
