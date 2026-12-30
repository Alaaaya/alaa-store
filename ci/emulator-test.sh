#!/usr/bin/env bash
# Alaa Store — emulator end-to-end test. Runs on a GitHub Actions runner
# (or any host) with an emulator ALREADY booted and adb on PATH.
# cwd must be the repo root; ci/serve must contain the APKs + catalogs
# (ci/build-test-apks.sh + ci/make-test-catalogs.py).
#
# Phases: search focus -> queue screenshot -> grid+D-pad -> install testapp v1
#         -> update to v2 -> bad-SHA entry refused -> store self-update to v2.
# PASS/FAIL lines go to ci/out/test-log.txt; screenshots to
# ci/out/screenshots/; uiautomator dumps to ci/out/dumps/.
# Exit code is nonzero if any check FAILs. No `set -e`: every phase runs
# and reports, even if an earlier one failed.
#
# UI facts this relies on (from app/src/com/alaa/store/{Strings,MainActivity}.java):
#   - Arabic is the default language; layout is forced LTR.
#   - The store's own card is pinned first in the grid and gets initial
#     focus; testapp card is next (one D-pad RIGHT at 1920x1080/320dpi,
#     4 columns). Details screen focuses the primary button.
#   - Primary button labels: تثبيت (install) / تحديث (update) / فتح (open).
#     The status badge shows the same word but is NOT clickable, so the
#     click helper only taps enabled, clickable nodes (Buttons for actions).
#   - Hash-mismatch error is an AlertDialog whose message contains
#     "SHA-256"; its OK button is تمام.
#   - System installer confirmation is handled by tapping an enabled
#     button labelled Install/Update/Install anyway/تثبيت/تحديث whenever
#     one appears while waiting for the package version to change. The
#     store's own primary button is disabled while busy, so it is never
#     tapped by that loop.
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"

STORE_PKG=com.alaa.store
TEST_PKG=com.alaa.testapp
OUT=ci/out
SHOTS=$OUT/screenshots
DUMPS=$OUT/dumps
LOG=$OUT/test-log.txt
mkdir -p "$SHOTS" "$DUMPS"
: > "$LOG"

FAILS=0
PASSES=0
log()  { printf '%s\n' "$*" | tee -a "$LOG"; }
pass() { PASSES=$((PASSES + 1)); log "PASS: $*"; }
fail() { FAILS=$((FAILS + 1));  log "FAIL: $*"; }
check() { # check <description> <command...>
  local desc="$1"; shift
  if "$@" >>"$LOG" 2>&1; then pass "$desc"; else fail "$desc"; fi
}

# ---------------------------------------------------------------- helpers

shot() { # shot <name>
  adb exec-out screencap -p > "$SHOTS/$1" 2>>"$LOG"
  if [ -s "$SHOTS/$1" ]; then log "screenshot: $SHOTS/$1 ($(stat -c%s "$SHOTS/$1") bytes)"
  else log "WARN: screenshot $1 is empty"; fi
}

DUMP_XML=$OUT/window_dump.xml
dump_ui() { # dump_ui [keep-as]  -> refreshes $DUMP_XML, returns nonzero on failure
  local i
  for i in 1 2 3; do
    if adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>>"$LOG" \
       && adb pull /sdcard/window_dump.xml "$DUMP_XML" >/dev/null 2>>"$LOG" \
       && [ -s "$DUMP_XML" ]; then
      [ -n "${1:-}" ] && cp "$DUMP_XML" "$DUMPS/$1"
      return 0
    fi
    sleep 2
  done
  return 1
}

# Small uiautomator-XML helper: find nodes by exact text/content-desc.
UI_PY=$OUT/ui_helper.py
cat > "$UI_PY" <<'PYEOF'
import re, sys
import xml.etree.ElementTree as ET

# usage: ui_helper.py <dump.xml> click <text> [button]
#        ui_helper.py <dump.xml> has-button <text>
#        ui_helper.py <dump.xml> has-text <substring>
# click prints "x y" of the best match: enabled+clickable first, then
# largest area (a grid card beats the same-word header/badge text).
path, mode, needle = sys.argv[1], sys.argv[2], sys.argv[3]
button_only = len(sys.argv) > 4 and sys.argv[4] == "button"
try:
    root = ET.parse(path).getroot()
except Exception as e:
    print("parse error: %s" % e, file=sys.stderr); sys.exit(2)

def bounds(node):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    return tuple(int(v) for v in m.groups()) if m else None

matches = []
for node in root.iter("node"):
    text = node.get("text", "") or ""
    desc = node.get("content-desc", "") or ""
    if mode == "has-text":
        if needle in text or needle in desc:
            matches.append(node)
        continue
    if text != needle and desc != needle:
        continue
    if button_only and "Button" not in (node.get("class", "") or ""):
        continue
    if node.get("enabled") != "true":
        continue
    matches.append(node)

if mode in ("has-text", "has-button"):
    # has-button: needle must be an enabled clickable Button with that text
    if mode == "has-button":
        matches = [n for n in matches
                   if "Button" in (n.get("class", "") or "")
                   and n.get("clickable") == "true"]
    sys.exit(0 if matches else 1)

cands = []
for node in matches:
    b = bounds(node)
    if not b:
        continue
    area = (b[2] - b[0]) * (b[3] - b[1])
    score = (1 if node.get("clickable") == "true" else 0, area)
    cands.append((score, (b[0] + b[2]) // 2, (b[1] + b[3]) // 2))
if not cands:
    sys.exit(1)
cands.sort(reverse=True)
print(cands[0][1], cands[0][2])
PYEOF

click_text() { # click_text <exact text> [button]  (retries with fresh dumps)
  local text="$1" kind="${2:-}" i xy
  for i in 1 2 3 4 5; do
    if dump_ui; then
      xy=$(python3 "$UI_PY" "$DUMP_XML" click "$text" $kind 2>>"$LOG") && [ -n "$xy" ] && {
        log "tap '$text' at $xy"
        adb shell input tap $xy >>"$LOG" 2>&1
        sleep 2
        return 0
      }
    fi
    sleep 2
  done
  log "WARN: could not tap '$text'"
  return 1
}

wait_for_text() { # wait_for_text <substring> <timeout-sec> [dump-name]
  local needle="$1" timeout="${2:-60}" deadline=$((SECONDS + ${2:-60}))
  while [ "$SECONDS" -lt "$deadline" ]; do
    if dump_ui "${3:-}" && python3 "$UI_PY" "$DUMP_XML" has-text "$needle" 2>>"$LOG"; then
      return 0
    fi
    sleep 3
  done
  log "WARN: timed out (${timeout}s) waiting for text: $needle"
  dump_ui "${3:-}" || true
  return 1
}

has_button() { # has_button <exact label>  (uses a fresh dump)
  dump_ui && python3 "$UI_PY" "$DUMP_XML" has-button "$1" 2>>"$LOG"
}

version_code() { # version_code <pkg> -> prints code or empty
  adb shell dumpsys package "$1" 2>/dev/null \
    | grep -m1 -o 'versionCode=[0-9]*' | cut -d= -f2 | tr -d '\r'
}

# Tap a system-installer confirmation button if one is on screen.
tap_installer_confirm() {
  dump_ui || return 1
  local label xy
  for label in "Install" "Update" "Install anyway" "INSTALL" "UPDATE" \
               "تثبيت" "تحديث" "More details"; do
    xy=$(python3 "$UI_PY" "$DUMP_XML" click "$label" button 2>/dev/null) && [ -n "$xy" ] && {
      log "installer dialog: tapping '$label' at $xy"
      adb shell input tap $xy >>"$LOG" 2>&1
      sleep 2
      return 0
    }
  done
  return 1
}

wait_version() { # wait_version <pkg> <code> <timeout-sec>
  local pkg="$1" want="$2" deadline=$((SECONDS + ${3:-180})) got=""
  while [ "$SECONDS" -lt "$deadline" ]; do
    got=$(version_code "$pkg")
    [ "$got" = "$want" ] && { log "$pkg versionCode=$got"; return 0; }
    tap_installer_confirm || true
    sleep 3
  done
  log "WARN: $pkg versionCode is '${got:-<not installed>}', wanted $want"
  return 1
}

launch_store() {
  adb shell am force-stop "$STORE_PKG" >>"$LOG" 2>&1
  sleep 1
  adb shell am start -W -n "$STORE_PKG/.MainActivity" >>"$LOG" 2>&1
  # Grid is up once the testapp card (or at least the store card) shows.
  wait_for_text "تطبيق الاختبار" 90 || wait_for_text "متجر علاء" 30
}

open_details() { # open_details <arabic app name> <package>
  click_text "$1" || return 1
  wait_for_text "الحزمة: $2" 30
}

key() { adb shell input keyevent "$1" >>"$LOG" 2>&1; sleep 1; }

# ------------------------------------------------------------------- setup

log "== Alaa Store emulator test $(date -u +%FT%TZ) =="
for f in ci/serve/AlaaStore-v1.apk ci/serve/AlaaStore-v2.apk \
         ci/serve/TestApp-v1.apk ci/serve/TestApp-v2.apk \
         ci/serve/catalog.json ci/serve/catalog-phase2.json \
         ci/serve/catalog-badsha.json ci/serve/catalog-selfupdate.json; do
  [ -f "$f" ] || { fail "missing $f (build/catalog step did not run)"; }
done
[ "$FAILS" -gt 0 ] && { log "RESULT: $PASSES passed, $FAILS failed"; exit 1; }

# HTTP server for catalog + APKs (emulator reaches it as 10.0.2.2:8765).
# Write the pid file from the repo root so the background job cannot race
# the relative ../out path used after the subshell cd.
mkdir -p "$OUT"
(cd ci/serve && nohup python3 -m http.server 8765 --bind 0.0.0.0 \
   > "$ROOT/$OUT/http-server.log" 2>&1 & echo $! > "$ROOT/$OUT/http-server.pid")
for _ in 1 2 3 4 5 6 7 8 9 10; do
  [ -s "$OUT/http-server.pid" ] && break
  sleep 0.2
done
HTTP_PID=$(cat "$OUT/http-server.pid")
trap 'kill "$HTTP_PID" 2>/dev/null || true' EXIT
sleep 2
check "catalog served on http://127.0.0.1:8765/catalog.json" \
  curl -fsS -o /dev/null http://127.0.0.1:8765/catalog.json

adb wait-for-device
for i in $(seq 1 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
log "device: $(adb shell getprop ro.product.model 2>/dev/null | tr -d '\r') / API $(adb shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r')"
log "wm size before: $(adb shell wm size 2>/dev/null | tr -d '\r') / density: $(adb shell wm density 2>/dev/null | tr -d '\r')"
adb shell wm size 1920x1080 >>"$LOG" 2>&1
adb shell wm density 320 >>"$LOG" 2>&1
sleep 2
log "wm size after: $(adb shell wm size 2>/dev/null | tr -d '\r') / density: $(adb shell wm density 2>/dev/null | tr -d '\r')"

# Clean slate, then install store v1.
adb shell pm uninstall "$TEST_PKG" >>"$LOG" 2>&1 || true
adb shell pm uninstall "$STORE_PKG" >>"$LOG" 2>&1 || true
check "adb install AlaaStore-v1.apk" adb install ci/serve/AlaaStore-v1.apk
log "store versionCode after install: $(version_code "$STORE_PKG")"

# Allow the store to install packages (unknown-sources appop). Try the
# plain and --uid forms; pm grant is a no-op for this permission but harmless.
adb shell appops set "$STORE_PKG" REQUEST_INSTALL_PACKAGES allow >>"$LOG" 2>&1 || true
adb shell cmd appops set --uid "$STORE_PKG" REQUEST_INSTALL_PACKAGES allow >>"$LOG" 2>&1 || true
adb shell pm grant "$STORE_PKG" android.permission.REQUEST_INSTALL_PACKAGES >>"$LOG" 2>&1 || true
adb shell appops get "$STORE_PKG" REQUEST_INSTALL_PACKAGES >>"$LOG" 2>&1 || true

# ------------------------------------------------- phase 1: grid + install

log "== phase 1: grid, D-pad, install testapp v1 =="
if launch_store; then pass "store launches and loads catalog (phase 1)"
else fail "store launches and loads catalog (phase 1)"; fi
sleep 2
dump_ui 01-grid.xml || true
shot 01-grid.png

# Search must keep focus after the first typed character. The grid rebuilds
# on each change; losing focus here drops the rest of the query.
if click_text "بحث بالاسم أو الوصف"; then
  adb shell input text "z" >>"$LOG" 2>&1
  sleep 2
  if dump_ui 01-search.xml && python3 - "$DUMP_XML" >>"$LOG" 2>&1 <<'PY'
import sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
focused = [n for n in root.iter("node") if n.get("focused") == "true"]
ok = any("EditText" in (n.get("class") or "") for n in focused)
sys.exit(0 if ok else 1)
PY
  then
    pass "search field keeps focus after the first typed character"
  else
    fail "search field keeps focus after the first typed character"
  fi
  shot 01-search.png
else
  fail "search field keeps focus after the first typed character"
fi
launch_store || fail "store relaunch after search focus check"
sleep 2

# Queue screen is part of the new UI; keep a screenshot even when it is empty.
if click_text "الطابور" button; then
  if wait_for_text "طابور التنزيل" 20 06-queue.xml; then
    pass "queue screen opens"
  else
    fail "queue screen opens"
  fi
  shot 06-queue.png
  key 4
  sleep 2
else
  fail "queue screen opens"
  shot 06-queue.png
fi
launch_store || fail "store relaunch after queue screenshot"
sleep 2
dump_ui 01-grid.xml || true

# D-pad: initial focus is the store card (pinned first); RIGHT -> testapp.
key 22   # DPAD_RIGHT
shot 01b-dpad-right.png
key 20   # DPAD_DOWN (single row: focus should stay / not crash)
key 19   # DPAD_UP
key 66   # ENTER/OK -> open focused card's details
if wait_for_text "الحزمة: $TEST_PKG" 20 02-details.xml; then
  pass "D-pad RIGHT+OK opens testapp details"
else
  log "D-pad path did not land on testapp details; falling back to tap-by-text"
  adb shell input keyevent 4 >>"$LOG" 2>&1; sleep 2   # BACK to grid if needed
  if open_details "تطبيق الاختبار" "$TEST_PKG"; then
    pass "testapp details open (tap fallback; D-pad focus assumption wrong?)"
  else
    fail "testapp details open"
  fi
  dump_ui 02-details.xml || true
fi
shot 02-details.png

if has_button "تثبيت"; then pass "details shows Install button (تثبيت)"
else fail "details shows Install button (تثبيت)"; dump_ui 02-no-install-button.xml || true; fi

click_text "تثبيت" button || fail "tap Install button"
if wait_version "$TEST_PKG" 1 180; then
  pass "testapp installed at versionCode=1 (system confirm handled)"
else
  fail "testapp installed at versionCode=1"
  dump_ui 02-install-failed.xml || true
  if python3 "$UI_PY" "$DUMP_XML" has-text "لازم تسمح بالتثبيت" 2>/dev/null; then
    log "NOTE: unknown-sources dialog shown — appops grant did not take effect"
  fi
fi
sleep 3
shot 02b-installed.png

# ---------------------------------------------------- phase 2: update to v2

log "== phase 2: catalog-phase2 -> update testapp to v2 =="
cp ci/serve/catalog-phase2.json ci/serve/catalog.json
curl -fsS http://127.0.0.1:8765/catalog.json >>"$LOG" 2>&1 || true
launch_store || fail "store relaunch (phase 2)"
open_details "تطبيق الاختبار" "$TEST_PKG" || fail "open testapp details (phase 2)"
sleep 1
dump_ui 03-update.xml || true
shot 03-update.png
if has_button "تحديث"; then pass "update detected: Update button (تحديث) present"
else fail "update detected: Update button (تحديث) present"; fi

click_text "تحديث" button || fail "tap Update button (phase 2)"
if wait_version "$TEST_PKG" 2 180; then pass "testapp updated to versionCode=2"
else fail "testapp updated to versionCode=2"; dump_ui 03-update-failed.xml || true; fi
sleep 3
shot 03b-updated.png

# ------------------------------------------------------- phase 3: bad SHA

log "== phase 3: catalog-badsha (v3 entry, zero SHA) must be refused =="
cp ci/serve/catalog-badsha.json ci/serve/catalog.json
launch_store || fail "store relaunch (bad-sha phase)"
open_details "تطبيق الاختبار" "$TEST_PKG" || fail "open testapp details (bad-sha phase)"
if has_button "تحديث"; then pass "bad-sha entry offers Update (v3 > v2)"
else fail "bad-sha entry offers Update (v3 > v2)"; fi

click_text "تحديث" button || fail "tap Update button (bad-sha phase)"
if wait_for_text "SHA-256" 90 04-badsha.xml; then
  pass "hash-mismatch error dialog shown (contains SHA-256)"
else
  fail "hash-mismatch error dialog shown (contains SHA-256)"
fi
shot 04-badsha.png
if [ "$(version_code "$TEST_PKG")" = "2" ]; then
  pass "testapp still versionCode=2 after bad-SHA attempt (not replaced)"
else
  fail "testapp still versionCode=2 after bad-SHA attempt (got '$(version_code "$TEST_PKG")')"
fi
# Dismiss the dialog (تمام = OK), BACK as fallback.
click_text "تمام" button || key 4
sleep 2

# -------------------------------------------------- phase 4: self-update

log "== phase 4: catalog-selfupdate -> store updates itself to v2 =="
cp ci/serve/catalog-selfupdate.json ci/serve/catalog.json
launch_store || fail "store relaunch (self-update phase)"
open_details "متجر علاء" "$STORE_PKG" || fail "open store self details"
sleep 1
dump_ui 05-self-details.xml || true
shot 05a-self-details.png
if has_button "تحديث"; then pass "self-update offered: Update button (تحديث) on store entry"
else fail "self-update offered: Update button (تحديث) on store entry"; fi

click_text "تحديث" button || fail "tap Update button (self-update)"
# Updating our own package kills the store process; dumpsys still answers.
if wait_version "$STORE_PKG" 2 180; then pass "store self-updated to versionCode=2"
else fail "store self-updated to versionCode=2"; dump_ui 05-selfupdate-failed.xml || true; fi

sleep 3
launch_store || fail "store relaunch after self-update"
sleep 2
dump_ui 05-selfupdate.xml || true
shot 05-selfupdate.png
if [ "$(version_code "$STORE_PKG")" = "2" ]; then
  pass "store still versionCode=2 after relaunch"
else
  fail "store still versionCode=2 after relaunch"
fi

# ------------------------------------------------------------------ result

log "== RESULT: $PASSES passed, $FAILS failed =="
ls -la "$SHOTS" >>"$LOG" 2>&1 || true

# android-emulator-runner waits for the emulator process tree after this
# script returns. On current emulator builds, crashpad_handler can stay
# alive after `adb emu kill` and the job then sits until timeout-minutes
# even when every check passed. Stop those leftovers only on GitHub Actions
# so a local emulator used for measurement stays up.
if [ "${GITHUB_ACTIONS:-}" = "true" ]; then
  adb emu kill >>"$LOG" 2>&1 || true
  sleep 3
  pkill -TERM -f '[c]rashpad_handler' >>"$LOG" 2>&1 || true
  sleep 1
  pkill -KILL -f '[c]rashpad_handler' >>"$LOG" 2>&1 || true
  pkill -KILL -f '[q]emu-system' >>"$LOG" 2>&1 || true
fi

[ "$FAILS" -eq 0 ]
