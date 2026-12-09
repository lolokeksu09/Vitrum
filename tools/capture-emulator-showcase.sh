#!/usr/bin/env bash
set -euo pipefail

# Captures real Android 13 emulator pixels from a DEBUG Vitrum build.
# Demo.kt injects in-memory example.com-only fixture data and NEVER starts a VPN.
# No real server URLs, subscriptions, credentials, or personal app data are used.
if [[ "${CI:-}" != "true" ]]; then
  echo "::error::This screenshot script is for CI's isolated Android emulator only."
  exit 1
fi

SDK="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
MANAGER="$(find "$SDK/cmdline-tools" -maxdepth 3 -type f -name sdkmanager | head -n 1)"
test -n "$MANAGER" || { echo "::error::Missing Android sdkmanager"; exit 1; }
"$MANAGER" "platforms;android-37.0" "build-tools;37.0.0"

# Production ARM64 native runtime cannot execute on this x86_64 emulator.
# Change ABI for the temporary DEBUG UI build only. Do not commit this patch.
grep -Fq 'abiFilters += listOf("arm64-v8a")' app/build.gradle.kts
sed -i 's/abiFilters += listOf("arm64-v8a")/abiFilters += listOf("x86_64")/' app/build.gradle.kts
tools/FETCH_BINARIES.sh --linux
./gradlew :app:assembleDebug --no-daemon --console=plain
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm clear app.rayclient

mkdir -p emulator-showcase/captures emulator-showcase
{
  echo 'Origin: Vitrum source debug build on Android 13 x86_64 emulator'
  echo 'Source revision:' "$GITHUB_SHA"
  echo 'Android version:' "$(adb shell getprop ro.build.version.release)"
  echo 'Emulator ABI:' "$(adb shell getprop ro.product.cpu.abi)"
  echo 'Source fixtures: app/src/main/java/app/rayclient/Demo.kt'
  echo 'Fixtures: synthetic example.com servers and in-memory states only'
  echo 'Networking: no VPN tunnel is started, no servers or subscriptions are contacted'
  echo 'Limitations: not a screenshot of the signed ARM64 release APK; not VPN QA'
} > emulator-showcase/verification.txt

# Status-bar cosmetics do not alter any UI or connection behavior.
adb shell settings put system time_12_24 24 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global window_animation_scale 0 || true

capture() {
  local name="$1" screen="$2" theme="$3" lang="$4"
  shift 4
  echo "Capturing real emulator view: $name"
  adb logcat -c
  adb shell am start -W -S -n app.rayclient/.MainActivity \
    --ez vitrum_demo true --ez vitrum_offline false \
    --es vitrum_screen "$screen" --es vitrum_theme "$theme" --es vitrum_lang "$lang" "$@" \
    > "emulator-showcase/$name-launch.txt" 2>&1
  sleep 4
  adb shell pidof app.rayclient >/dev/null || {
    echo "::error::Vitrum process stopped while rendering $name"
    adb logcat -d -b crash -v threadtime > "emulator-showcase/$name-crash.txt"
    exit 1
  }
  adb logcat -d -b crash -v threadtime > "emulator-showcase/$name-crash.txt"
  if grep -Eq 'Process: app\.rayclient|FATAL EXCEPTION.*app\.rayclient' "emulator-showcase/$name-crash.txt"; then
    echo "::error::Vitrum crash when capturing $name"; exit 1
  fi
  adb exec-out screencap -p > "emulator-showcase/captures/$name-android13-demo.png"
}

for screen in home servers routing shield settings game; do
  capture "$screen" "$screen" dark en
done
capture home-connected home dark en --es vitrum_state connected
capture home-empty home light en --es vitrum_state empty
capture home-connecting home dark en --es vitrum_state connecting
capture home-switching home dark en --es vitrum_state switching
capture home-blocked home light en --es vitrum_state blocked
capture home-error home light en --es vitrum_state error
capture game-results game-results dark en
capture diagnostics settings:diagnostics light en
# Verify large-font screenshots without permanently changing the runner setting.
adb shell settings put system font_scale 1.5
capture routing-large routing light ru
capture settings-large settings light ru
adb shell settings put system font_scale 2.0
capture home-200 home light ru --es vitrum_state connected
capture servers-200 servers dark en
capture shield-200 shield light ru
capture routing-200 routing dark en
capture settings-200 settings dark en
adb shell settings put system font_scale 1.0

# Exercise real bottom-tab navigation with synthetic disconnected data.
# The XML hierarchy is not a real user's data and never triggers a network test.
capture navigation-home home dark en
dump_ui() {
  local name="$1"
  adb shell uiautomator dump /sdcard/vitrum-ui.xml >/dev/null
  adb pull /sdcard/vitrum-ui.xml "emulator-showcase/$name.xml" >/dev/null
}
tap_label() {
  local name="$1" label="$2" point
  dump_ui "$name"
  point="$(python3 tools/showcase-ui-assert.py "emulator-showcase/$name.xml" tap "$label")"
  adb shell input tap ${point}
  sleep 2
}
assert_label() {
  dump_ui "$1"
  python3 tools/showcase-ui-assert.py "emulator-showcase/$1.xml" assert "$2" | tee -a emulator-showcase/navigation.txt
}
# Expand the existing offline atlas via its actual visible accessibility node.
capture atlas-before servers dark en
dump_ui atlas-before
point="$(python3 tools/showcase-ui-assert.py emulator-showcase/atlas-before.xml tap-contains "Server map")"
adb shell input tap ${point}
sleep 2
dump_ui atlas-expanded
python3 tools/showcase-ui-assert.py emulator-showcase/atlas-expanded.xml assert-contains "Schematic map based on flags in names." | tee -a emulator-showcase/navigation.txt
adb exec-out screencap -p > emulator-showcase/captures/atlas-expanded-android13-demo.png
adb shell pidof app.rayclient >/dev/null
# Verify each independent service page renders its own controls.
capture settings-service settings:service dark en
assert_label settings-service "Updates"
python3 tools/showcase-ui-assert.py emulator-showcase/settings-service.xml absent "Root features" | tee -a emulator-showcase/navigation.txt
capture settings-traffic settings:traffic light en
assert_label settings-traffic "Traffic statistics"
adb shell settings put system font_scale 2.0
capture settings-diagnostics-200 settings:diagnostics dark en
assert_label settings-diagnostics-200 "Speed test"
adb shell settings put system font_scale 1.0
capture navigation-home home dark en
tap_label nav-home Servers
assert_label nav-servers "Search by name"
tap_label nav-servers-before-routes Routes
assert_label nav-routes Rules
tap_label nav-routes-before-settings Settings
assert_label nav-settings "Search settings"
adb shell input keyevent 4
sleep 2
assert_label nav-back Connect
adb shell pidof app.rayclient >/dev/null
adb logcat -d -b crash -v threadtime > emulator-showcase/navigation-crash.txt
! grep -Eq 'Process: app\.rayclient|FATAL EXCEPTION.*app\.rayclient' emulator-showcase/navigation-crash.txt


python3 - <<'PY'
import hashlib
from pathlib import Path
import struct

folder = Path("emulator-showcase/captures")
paths = [folder / f"{name}-android13-demo.png" for name in
         ["home", "servers", "routing", "shield", "settings", "game", "home-connected", "home-empty", "home-connecting", "home-switching", "home-blocked", "home-error", "atlas-expanded", "game-results", "diagnostics", "routing-large", "settings-large", "home-200", "servers-200", "shield-200", "routing-200", "settings-200", "settings-service", "settings-traffic", "settings-diagnostics-200"]]
digests = set()
for path in paths:
    raw = path.read_bytes()
    if not raw.startswith(b"\x89PNG\r\n\x1a\n"):
        raise SystemExit(f"Not a PNG: {path}")
    width, height = struct.unpack(">II", raw[16:24])
    if width < 600 or height < 1100 or len(raw) < 15000:
        raise SystemExit(f"Suspiciously small/empty capture: {path} ({width}x{height}, {len(raw)} bytes)")
    digest = hashlib.sha256(raw).hexdigest()
    if digest in digests:
        raise SystemExit(f"Duplicate screenshot: {path}")
    digests.add(digest)
    print(f"OK {path} | {width}x{height} | {len(raw)} bytes | SHA-256 {digest}")
print(f"PASS: {len(paths)} distinct real Android emulator screenshots captured")
PY

# The debug-only source edits are local; only screenshots and evidence are publishable.
test "$(git status --short app/build.gradle.kts | wc -l)" -eq 1
