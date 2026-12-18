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

# Verify the applied Compose configuration, not just SettingsProvider.
capture_font=1.0
capture_density=""
capture_scrolls=0
printf 'name\tfont\tdensity_dpi\twidth_dp\theight_dp\tscrolls\n' > emulator-showcase/captures/capture-context.tsv
set_capture_font() {
  capture_font="$1"
  adb shell settings put system font_scale "$1"
}
set_capture_density() {
  capture_density="$1"
  adb shell wm density "$1"
}
await_capture_profile() {
  local name="$1" attempt applied font density width height pid
  for attempt in 0 1 2 3 4 5; do
    pid="$(adb shell pidof app.rayclient | tr -d '\r' | awk '{print $1}')"
    applied=""
    if [[ "$pid" =~ ^[0-9]+$ ]]; then
      applied="$(adb logcat -d --pid="$pid" -v raw -s VitrumCapture:I | tr -d '\r' | grep -E '^profile font=[0-9.]+ density=[0-9]+ width=[0-9]+ height=[0-9]+$' | tail -n 1 || true)"
    fi
    if [[ -n "$applied" ]]; then
      read -r _ font density width height <<< "$applied"
      font="${font#font=}"; density="${density#density=}"
      width="${width#width=}"; height="${height#height=}"
      if awk -v actual="$font" -v expected="$capture_font" 'BEGIN {exit !(actual-expected < 0.001 && expected-actual < 0.001)}' &&
        [[ -z "$capture_density" || "$density" == "$capture_density" ]]; then
        confirmed_profile="$font"$'\t'"$density"$'\t'"$width"$'\t'"$height"
        return 0
      fi
    fi
    if [[ "$attempt" != 5 ]]; then sleep 1; fi
  done
  echo "Applied Compose profile not confirmed for $name (expected font=$capture_font density=${capture_density:-default}; observed $applied)" >&2
  return 1
}
capture_frame() {
  local name="$1"
  if ! await_capture_profile "$name"; then
    echo "::error::Refusing to capture unverified profile: $name"
    return 1
  fi
  adb exec-out screencap -p > "emulator-showcase/captures/$name-android13-demo.png"
  printf '%s\t%s\t%s\n' "$name" "$confirmed_profile" "$capture_scrolls" >> emulator-showcase/captures/capture-context.tsv
}
set_capture_font 1.0

# Verify the same process survived the profile wait. Preserve each attempt's
# crash evidence before any logcat clear or subsequent launch.
assert_capture_alive() {
  local name="$1" expected_pid="$2" evidence="$3" observed_pid
  adb logcat -d -b crash -v threadtime > "$evidence"
  observed_pid="$(adb shell pidof app.rayclient | tr -d '\r' | awk '{print $1}')"
  if [[ ! "$expected_pid" =~ ^[0-9]+$ || "$observed_pid" != "$expected_pid" ]] ||
    grep -Eq 'Process: app\.rayclient|FATAL EXCEPTION.*app\.rayclient' "$evidence"; then
    echo "::error::Vitrum process died or changed during capture $name (expected PID=$expected_pid, observed=$observed_pid)"
    return 1
  fi
}
capture() {
  local name="$1" screen="$2" theme="$3" lang="$4"
  shift 4
  echo "Capturing real emulator view: $name"
  capture_scrolls=0
  local attempt launch_pid ready
  # Only an initial, not-yet-navigated synthetic scene can be relaunched.
  for attempt in 1 2; do
    # Never clear first-attempt crash evidence when retrying the same scene.
    if [[ "$attempt" == 1 ]]; then adb logcat -c; fi
    adb shell am start -W -S -n app.rayclient/.MainActivity \
      --ez vitrum_demo true --ez vitrum_offline false \
      --es vitrum_screen "$screen" --es vitrum_theme "$theme" --es vitrum_lang "$lang" "$@" \
      > "emulator-showcase/$name-attempt-$attempt-launch.txt" 2>&1
    cp "emulator-showcase/$name-attempt-$attempt-launch.txt" "emulator-showcase/$name-launch.txt"
    launch_pid="$(adb shell pidof app.rayclient | tr -d '\r' | awk '{print $1}')"
    sleep 4
    assert_capture_alive "$name" "$launch_pid" "emulator-showcase/$name-attempt-$attempt-crash.txt"
    ready=0
    if await_capture_profile "$name"; then ready=1; fi
    # Always recheck, even on a profile timeout. A crash is never a retryable mismatch.
    assert_capture_alive "$name" "$launch_pid" "emulator-showcase/$name-attempt-$attempt-crash.txt"
    if [[ "$ready" == 1 ]]; then
      capture_frame "$name"
      assert_capture_alive "$name" "$launch_pid" "emulator-showcase/$name-attempt-$attempt-crash.txt"
      cp "emulator-showcase/$name-attempt-$attempt-crash.txt" "emulator-showcase/$name-crash.txt"
      return 0
    fi
    if [[ "$attempt" == 1 ]]; then
      printf 'PROFILE_RETRY: %s expected font=%s density=%s\n' "$name" "$capture_font" "${capture_density:-default}" | tee -a emulator-showcase/verification.txt
      adb shell settings put system font_scale "$capture_font"
      if [[ -n "$capture_density" ]]; then adb shell wm density "$capture_density"; fi
      # Check once more immediately before allowing the retry to clear logcat.
      assert_capture_alive "$name" "$launch_pid" "emulator-showcase/$name-attempt-$attempt-crash.txt"
    fi
  done
  echo "::error::Applied profile still unconfirmed after one initial-scene retry: $name"
  return 1
}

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

for screen in home servers routing shield settings game; do
  capture "$screen" "$screen" dark en
done
capture home-connected home dark en --es vitrum_state connected
assert_label home-connected "Disconnect"
capture home-empty home light en --es vitrum_state empty
assert_label home-empty "Add server"
tap_label home-empty-action "Add server"
assert_label home-empty-destination "Link"
adb shell input keyevent 4
sleep 2
assert_label home-empty-return "Add server"
capture home-connecting home dark en --es vitrum_state connecting
assert_label home-connecting "Cancel connection"
capture home-switching home dark en --es vitrum_state switching
assert_label home-switching "Disconnect"
capture home-blocked home light en --es vitrum_state blocked
assert_label home-blocked "Disconnect"
capture home-error home light en --es vitrum_state error
assert_label home-error "Connect"
assert_label home-error "Test connection error"
python3 tools/showcase-ui-assert.py emulator-showcase/home-error.xml absent "Тестовая ошибка подключения" | tee -a emulator-showcase/navigation.txt
capture home-selecting home dark en --es vitrum_state selecting
assert_label home-selecting "Selecting…"
capture home-unselected home dark en --es vitrum_state unselected
assert_label home-unselected "Select server"
tap_label home-unselected-action "Select server"
assert_label home-unselected-destination "Search by name"
adb shell input keyevent 4
sleep 2
assert_label home-unselected-return "Select server"
# Bounded scroll on an actual accessibility scrollable node; no guessed coordinates.
assert_game_label() {
  local name="$1" label="$2" mode="${3:-assert}" point attempt limit="${4:-4}"
  for ((attempt=0; attempt<=limit; attempt++)); do
    dump_ui "$name"
    if python3 tools/showcase-ui-assert.py "emulator-showcase/$name.xml" "$mode" "$label" 2>/dev/null; then
      printf 'PASS: game label %s (scrolls=%s)\n' "$label" "$attempt" | tee -a emulator-showcase/navigation.txt
      return 0
    fi
    if [[ "$attempt" == "$limit" ]]; then
      echo "::error::UI label not found after bounded scrolling: $label"
      return 1
    fi
    point="$(python3 tools/showcase-ui-assert.py "emulator-showcase/$name.xml" swipe-up "")"
    adb shell input swipe ${point} 650
    capture_scrolls=$((capture_scrolls + 1))
    sleep 1
  done
}
capture game-results game-results dark en
assert_label game-results "Test results"
assert_label game-results "Netherlands · Amsterdam"
assert_label game-results "No current recommendation"
assert_game_label game-compare-before "Compare"
tap_label game-compare-entry "Compare"
assert_game_label game-compare-selected "In comparison"
assert_game_label game-compare-panel "Compare HTTP measurements" assert-contains
assert_game_label game-compare-scale "Shared scale" assert-contains
capture_frame "game-comparison"
# Independent scene: keep the existing comparison/navigation assertions unchanged.
capture game-quality game-results dark en
assert_game_label game-quality-tail "P90: 50 ms" assert-contains
assert_game_label game-quality-burst "Longest no-reply streak: 0" assert-contains
assert_game_label game-quality-score "HTTP series score:" assert-contains
capture_frame game-quality-details
capture game-settings-before game dark en
tap_label game-settings-entry "Measurement settings"
assert_game_label game-settings-expanded "Save"
capture_frame "game-settings-expanded"
capture game-partial game-partial dark en
assert_game_label game-partial "Partial series"
capture game-busy game-busy light en
assert_label game-busy "Test running…"
capture game-empty game light en --es vitrum_state empty
assert_label game-empty "Add a server to run a test."
capture game-live game-live dark en --es vitrum_state connected
assert_game_label game-live "HTTP through Xray"
assert_game_label game-live-http-variation "HTTP variation" assert-contains
assert_game_label game-live-http-no-response "No HTTP response" assert-contains
set_capture_font 2.0
capture game-200 game-results light ru
assert_game_label game-200 "Результаты теста"
set_capture_font 1.0
capture diagnostics settings:diagnostics light en
# Verify large-font screenshots without permanently changing the runner setting.
# Additional home layout profiles keep the physical PNG size unchanged.
# Width is controlled by logical density on the isolated emulator.
original_density="$(adb shell wm density | tr -d '\r' | sed -n 's/^Override density: //p')"
pixel_width="$(adb shell wm size | tr -d '\r' | tail -n 1 | sed -E 's/.*: ([0-9]+)x[0-9]+/\1/')"
[[ "$pixel_width" =~ ^[0-9]+$ ]]
restore_home_profile() {
  if [[ -n "$original_density" ]]; then set_capture_density "$original_density"; else adb shell wm density reset; capture_density=""; fi
  set_capture_font 1.0
}
trap restore_home_profile EXIT
for width in 320 360 411 600; do
  set_capture_density "$((pixel_width * 160 / width))"
  set_capture_font 1.0
  printf 'Home target width=%s dp; %s; font scale=%s\n' "$width" "$(adb shell wm density | tr -d '\r' | tr '\n' ' ')" "$(adb shell settings get system font_scale | tr -d '\r')" >> emulator-showcase/verification.txt
  capture "home-width-$width" home dark en --es vitrum_state long-server
done
set_capture_density "$((pixel_width * 160 / 320))"
set_capture_font 1.3
capture home-320-130 home light ru --es vitrum_state connected
restore_home_profile
trap - EXIT
set_capture_font 1.5
capture routing-large routing light ru
capture settings-large settings light ru
set_capture_font 2.0
capture home-200 home light ru --es vitrum_state connected
capture servers-200 servers dark en
capture shield-200 shield light ru
capture routing-200 routing dark en
capture settings-200 settings dark en
set_capture_font 1.0

# Exercise real bottom-tab navigation with synthetic disconnected data.
# The XML hierarchy is not a real user's data and never triggers a network test.
capture navigation-home home dark en
# Verify primary labels and actual navigation from the redesigned Home.
# No tap starts a VPN or triggers a measurement.
assert_label home-action-idle "Connect"
tap_label home-server-entry "Germany · Frankfurt"
assert_label home-server-destination "Search by name"
adb shell input keyevent 4
sleep 2
assert_label home-server-return "Connect"
tap_label home-game-entry "Game mode"
assert_label home-game-destination "Smart Gaming 2.0"
capture_frame "home-game-entry"
adb shell input keyevent 4
sleep 2
assert_label home-game-return "Connect"
tap_label home-shield-entry "Privacy Shield"
assert_label home-shield-destination "Overview"
capture_frame "home-shield-entry"
adb shell input keyevent 4
sleep 2
assert_label home-shield-return "Connect"
# The removed atlas must not appear. Preserve country filtering via its existing dropdown.
capture catalog-rating servers dark en --es vitrum_state catalog-rating
assert_game_label catalog-rating-score "HTTP rating:" assert-contains
assert_game_label catalog-rating-count "Checks in 6h: 8 of 8"
capture_frame catalog-rating-evidence
capture catalog-country-before servers dark en
assert_label catalog-country-before "Search by name"
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-country-before.xml absent "Server map" | tee -a emulator-showcase/navigation.txt
tap_label catalog-country-open "All countries"
dump_ui catalog-country-menu
capture_frame "catalog-country-menu"
point="$(python3 tools/showcase-ui-assert.py emulator-showcase/catalog-country-menu.xml tap-contains "🇩🇪 Germany")"
adb shell input tap ${point}
sleep 2
assert_label catalog-country-filtered "Filtered servers: 1 of 9"
assert_label catalog-country-filtered "Germany · Frankfurt"
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-country-filtered.xml absent "Netherlands · Amsterdam" | tee -a emulator-showcase/navigation.txt
capture_frame "catalog-country-filtered"
# Closing the country menu must preserve the filter; clearing must restore the list.
tap_label catalog-country-reopen "Germany"
adb shell input keyevent 4
sleep 2
assert_label catalog-country-dismiss "Filtered servers: 1 of 9"
tap_label catalog-country-clear-menu "Germany"
tap_label catalog-country-reset-entry "All countries"
assert_label catalog-country-reset "All countries"
assert_label catalog-country-reset "Netherlands · Amsterdam"
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-country-reset.xml absent "Server map" | tee -a emulator-showcase/navigation.txt
capture catalog-empty servers dark en --es vitrum_state empty
assert_label catalog-empty "Nothing here yet"
capture catalog-filter-empty servers light en --es vitrum_query unmatched-fixture
assert_label catalog-filter-empty "Reset filters"
tap_label catalog-filter-reset "Reset filters"
assert_label catalog-filter-reset-result "Germany · Frankfurt"
capture catalog-offline servers dark en --ez vitrum_offline true
dump_ui catalog-offline
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-offline.xml assert-contains "No internet connection" | tee -a emulator-showcase/navigation.txt
capture catalog-busy servers light en --ez vitrum_sub_busy true
assert_label catalog-busy "Updating subscriptions…"
capture catalog-subscription-protected servers dark en --es vitrum_state catalog-subscription-protected
assert_game_label catalog-subscription-preserved "Previous servers preserved"
capture_frame catalog-subscription-preserved
# Real preview dialog on a detached synthetic proposal. Never apply the demo proposal.
capture catalog-review-protected servers dark en --es vitrum_state connected --ez vitrum_review_fixture true
assert_label catalog-review-protected "Subscription changes"
assert_game_label catalog-review-warning "The selected server will disappear. Updating is blocked while VPN is active." assert-contains
dump_ui catalog-review-protected-action
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-review-protected-action.xml assert-disabled "Apply" | tee -a emulator-showcase/navigation.txt
capture_frame catalog-review-protected
tap_label catalog-review-cancel "Cancel"
assert_label catalog-review-cancelled "Search by name"
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-review-cancelled.xml absent "Subscription changes" | tee -a emulator-showcase/navigation.txt
capture catalog-review-ready servers light en --ez vitrum_review_fixture true
assert_label catalog-review-ready "Subscription changes"
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-review-ready.xml assert-enabled "Apply" | tee -a emulator-showcase/navigation.txt
capture_frame catalog-review-ready
tap_label catalog-review-ready-cancel "Cancel"
assert_label catalog-review-ready-return "Search by name"
capture catalog-quality servers dark en --es vitrum_state catalog-quality
assert_label catalog-quality "No response"
assert_label catalog-quality "Measuring…"
capture catalog-quality-light servers light en --es vitrum_state catalog-quality
assert_label catalog-quality-light "No response"
assert_label catalog-quality-light "Measuring…"
capture catalog-quality-unknown servers light en --es vitrum_state catalog-quality --es vitrum_query Finland
assert_label catalog-quality-unknown "No data"
set_capture_font 2.0
capture catalog-country-large servers light ru
assert_label catalog-country-large "Поиск по названию"
python3 tools/showcase-ui-assert.py emulator-showcase/catalog-country-large.xml absent "Карта серверов" | tee -a emulator-showcase/navigation.txt
set_capture_font 1.0
# Verify each independent service page renders its own controls.
capture settings-service settings:service dark en
assert_label settings-service "Updates"
python3 tools/showcase-ui-assert.py emulator-showcase/settings-service.xml absent "update.json address (optional)" | tee -a emulator-showcase/navigation.txt
assert_game_label settings-service-custom "Custom update source"
tap_label settings-service-custom-entry "Custom update source"
assert_game_label settings-service-custom-expanded "update.json address (optional)"
capture_frame "settings-custom"
assert_game_label settings-service-format "Update file format"
tap_label settings-service-format "Update file format"
assert_game_label settings-service-format-open "version" assert-contains
capture settings-service-memory-entry settings:service light en
assert_game_label settings-service-memory "Memory limit"
python3 tools/showcase-ui-assert.py emulator-showcase/settings-service-memory.xml absent "128 MiB" | tee -a emulator-showcase/navigation.txt
tap_label settings-service-memory "Memory limit"
assert_game_label settings-service-memory-open "128 MiB"
assert_game_label settings-service-memory-256 "256 MiB"
capture_frame "settings-service-memory"
set_capture_font 2.0
capture settings-service-200 settings:service dark ru
assert_game_label settings-service-200-updates "Обновления"
assert_game_label settings-service-200-memory "Ограничение памяти"
set_capture_font 1.0
python3 tools/showcase-ui-assert.py emulator-showcase/settings-service.xml absent "Root features" | tee -a emulator-showcase/navigation.txt
capture settings-traffic settings:traffic light en --es vitrum_traffic sample
assert_label settings-traffic "Traffic statistics"
assert_label settings-traffic "Traffic analytics"
assert_game_label traffic-today-entry "Today"
tap_label traffic-today-entry "Today"
assert_game_label traffic-today-selected "Days with records: 1/1"
capture_frame "traffic-today"
capture traffic-empty settings:traffic dark en --es vitrum_traffic empty
assert_game_label traffic-empty "No data for this period."
assert_game_label traffic-reset-entry "Reset statistics"
tap_label traffic-reset-entry "Reset statistics"
assert_label traffic-reset-confirm "Clear"
adb shell input keyevent 4
sleep 2
assert_game_label traffic-reset-cancel "Reset statistics"
capture shield-navigation shield dark en
tap_label shield-checks-entry "Checks"
assert_game_label shield-checks "Check connection and ports"
tap_label shield-history-entry "History"
assert_label shield-history "Diagnostic history"
capture_frame "shield-history"
tap_label shield-overview-return "Overview"
assert_game_label shield-overview-return "Total items"
set_capture_font 2.0
capture traffic-200 settings:traffic light ru --es vitrum_traffic sample
assert_game_label traffic-200 "Аналитика трафика"
# Keep 200% across consecutive large-font scenarios; avoid a competing reset.
capture settings-diagnostics-200 settings:diagnostics dark en
assert_label settings-diagnostics-200 "Connection check"
assert_game_label settings-diagnostics-200-speed "Speed test"
set_capture_font 1.0
# Appearance: effective palette, existing selectors and large font; no preference mutations.
capture appearance-dark settings:look dark en
assert_label appearance-dark "Theme preview"
assert_label appearance-dark "Dark"
assert_game_label appearance-dark-language "Language"
assert_game_label appearance-dark-notification "Show speed in the notification"
capture appearance-light settings:look light en
assert_label appearance-light "Theme preview"
assert_label appearance-light "Light"
set_capture_font 2.0
capture appearance-200 settings:look dark ru
assert_game_label appearance-200-preview "Предпросмотр темы"
assert_game_label appearance-200-language "Русский"
set_capture_font 1.0
# Traffic limit disclosure; no limit change or permission request.
capture traffic-limit-entry settings:traffic dark en --es vitrum_traffic sample
assert_game_label traffic-limit-entry "Configure limit"
tap_label traffic-limit-entry "Configure limit"
assert_game_label traffic-limit-expanded "Monthly limit, GB"
capture_frame "traffic-limit-expanded"
# Backup presentation only: Demo deliberately rejects actual backup operations.
capture data-compact settings:data dark en
assert_label data-compact "Save backup"
assert_label data-compact "Restore"
assert_game_label data-contents "Backup contents"
python3 tools/showcase-ui-assert.py emulator-showcase/data-contents.xml absent "Stability history, log and databases." | tee -a emulator-showcase/navigation.txt
tap_label data-contents "Backup contents"
assert_game_label data-included "Servers, subscriptions, rules and settings."
assert_game_label data-excluded "Stability history, log and databases."
capture_frame "data-expanded"
capture data-reset-entry settings:data light en
assert_game_label data-reset-notice "VPN will disconnect and the app will close. Reset cannot be undone."
assert_game_label data-reset-action "Erase everything"
tap_label data-reset-action "Erase everything"
assert_label data-reset-confirm "Erase all data?"
adb shell input keyevent 4
sleep 2
assert_game_label data-reset-cancel "Erase everything"
set_capture_font 2.0
capture data-200 settings:data light ru
assert_game_label data-200-save "Сохранить копию"
assert_game_label data-200-reset "Стереть всё"
set_capture_font 1.0
capture settings-search settings dark en --es vitrum_settings_query backup
assert_label settings-search "Search results"
assert_label settings-search "Data and backups"
tap_label settings-search-entry "Data and backups"
assert_label settings-data "Save backup"
assert_game_label settings-data-erase "Erase everything"
tap_label settings-data-erase-entry "Erase everything"
assert_label settings-data-confirm "Erase all data?"
adb shell input keyevent 4
sleep 2
assert_game_label settings-data-cancel "Erase everything"
adb shell input keyevent 4
sleep 2
assert_label settings-search-return "Search results"
# A real tab switch and configuration change must retain the search and selected page.
tap_label settings-search-reopen "Data and backups"
assert_label nav-data-before-switch "Save backup"
tap_label nav-data-home "Home"
assert_label nav-data-home-result "Connect"
tap_label nav-home-settings "Settings"
assert_label nav-data-retained "Save backup"
# Rotate the isolated emulator and restore its previous settings even on failure.
old_rotation="$(adb shell settings get system user_rotation | tr -d '\r')"
old_auto_rotation="$(adb shell settings get system accelerometer_rotation | tr -d '\r')"
restore_rotation() {
  if [[ "$old_rotation" == null ]]; then adb shell settings delete system user_rotation; else adb shell settings put system user_rotation "$old_rotation"; fi
  if [[ "$old_auto_rotation" == null ]]; then adb shell settings delete system accelerometer_rotation; else adb shell settings put system accelerometer_rotation "$old_auto_rotation"; fi
}
trap restore_rotation EXIT
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 4
assert_game_label nav-data-landscape "Save backup"
capture_frame "nav-data-landscape"
restore_rotation
trap - EXIT
sleep 4
assert_game_label nav-data-portrait "Save backup"
capture_frame "nav-data-portrait"
python3 - <<'PYROTATION'
import struct
from pathlib import Path
for mode in ("landscape", "portrait"):
    data = Path(f"emulator-showcase/captures/nav-data-{mode}-android13-demo.png").read_bytes()
    assert data.startswith(b"\x89PNG\r\n\x1a\n"), mode
    width, height = struct.unpack(">II", data[16:24])
    assert (width > height if mode == "landscape" else height > width), (mode, width, height)
    print(f"PASS: actual {mode} frame {width}x{height}")
PYROTATION
adb shell input keyevent 4
sleep 2
assert_label nav-search-retained "Search results"
tap_label settings-search-clear "Clear search"
assert_label settings-search-cleared "Connection and network"
capture settings-search-empty settings light en --es vitrum_settings_query unmatched-fixture
assert_label settings-search-empty "No results found"
tap_label settings-search-reset "Reset search"
assert_label settings-search-reset-result "Connection and network"
# App routing: Demo-only mode toggle, picker filtering and cancellation; no saved changes.
capture routing-apps-entry routing dark en
tap_label routing-apps-entry "Apps"
assert_label routing-apps-main "Routing mode"
tap_label routing-apps-main "Selected only"
assert_game_label routing-apps-select "Choose apps (" assert-contains
capture_frame "routing-apps"
# Use the existing contains lookup for a dynamic selected count.
dump_ui routing-apps-select
point="$(python3 tools/showcase-ui-assert.py emulator-showcase/routing-apps-select.xml tap-contains "Choose apps (")"
adb shell input tap ${point}
sleep 2
assert_label routing-app-picker "Show selected"
assert_label routing-app-picker "Package names"
tap_label routing-app-picker "Show selected"
assert_label routing-app-selected-filter "Show selected"
tap_label routing-app-selected-filter "Show selected"
tap_label routing-app-picker "Search"
adb shell input text app.rayclient
adb shell input keyevent 4
sleep 2
assert_label routing-app-search "Vitrum"
assert_label routing-app-search "app.rayclient"
capture_frame "routing-app-picker"
tap_label routing-app-search "Cancel"
capture routing-app-preview-entry routing light en
assert_game_label routing-app-preview "Check app route"
tap_label routing-app-preview "Check app route"
assert_label routing-app-preview-list "Find an app"
tap_label routing-app-preview-list "Find an app"
adb shell input text app.rayclient
adb shell input keyevent 4
sleep 2
assert_label routing-app-preview-search "Vitrum"
assert_label routing-app-preview-search "app.rayclient"
capture_frame "routing-app-preview"
tap_label routing-app-preview-search "Vitrum"
assert_label routing-app-preview-form "Change app"
tap_label routing-app-preview-form "Change app"
assert_label routing-app-preview-return "Find an app"
adb shell input keyevent 4
sleep 2
# Profile selection: test real accessibility selected state, not the decorative checkmark.
capture routing-profile-selection routing dark en --ez vitrum_profile_menu true
tap_label routing-profile-menu-open "QA profile A"
dump_ui routing-profile-menu-before
python3 tools/showcase-ui-assert.py emulator-showcase/routing-profile-menu-before.xml assert-selected "QA profile A" | tee -a emulator-showcase/navigation.txt
python3 tools/showcase-ui-assert.py emulator-showcase/routing-profile-menu-before.xml assert-unselected "QA profile B" | tee -a emulator-showcase/navigation.txt
capture_frame routing-profile-menu-before
tap_label routing-profile-menu-before "QA profile B"
assert_label routing-profile-switch "QA profile B"
tap_label routing-profile-switch "QA profile B"
dump_ui routing-profile-menu-after
python3 tools/showcase-ui-assert.py emulator-showcase/routing-profile-menu-after.xml assert-unselected "QA profile A" | tee -a emulator-showcase/navigation.txt
python3 tools/showcase-ui-assert.py emulator-showcase/routing-profile-menu-after.xml assert-selected "QA profile B" | tee -a emulator-showcase/navigation.txt
capture_frame routing-profile-menu-after
adb shell input keyevent 4
sleep 2
assert_label routing-profile-menu-return "QA profile B"
# Rules presentation: expand/collapse, editor and preview cancellation, no saved mutations.
capture routing-rules-compact routing dark en
assert_game_label routing-rules-flow "Routing flow"
python3 tools/showcase-ui-assert.py emulator-showcase/routing-rules-flow.xml absent "Android TUN" | tee -a emulator-showcase/navigation.txt
tap_label routing-rules-flow "Routing flow"
assert_game_label routing-rules-tun "Android TUN"
assert_game_label routing-rules-xray "Xray rules"
capture_frame "routing-rules-expanded"
capture routing-rules-editor-entry routing dark en
assert_game_label routing-rules-add "Add rule"
tap_label routing-rules-add "Add rule"
assert_label routing-rules-editor "Rule"
tap_label routing-rules-editor "Cancel"
capture routing-rules-preview-entry routing light en
assert_game_label routing-rules-preview "Check app route"
tap_label routing-rules-preview "Check app route"
assert_label routing-rules-preview-dialog "App route · based on settings"
adb shell input keyevent 4
sleep 2
assert_game_label routing-rules-preview-return "Check app route"
set_capture_font 2.0
capture routing-rules-200 routing dark ru
assert_game_label routing-rules-200-flow "Схема маршрутизации"
assert_game_label routing-rules-200-add "Новое правило"
set_capture_font 1.0
# Long rules: independently scroll to the first and last real row, open editor and cancel.
capture routing-long-entry routing dark en --ez vitrum_long_rules true
assert_game_label routing-long-first "qa-rule-01.example.com" assert-contains 8
capture_frame "routing-long-first"
assert_game_label routing-long-last "qa-rule-24.example.com" assert-contains 24
capture_frame "routing-long-last"
point="$(python3 tools/showcase-ui-assert.py emulator-showcase/routing-long-last.xml tap-contains "qa-rule-24.example.com")"
adb shell input tap ${point}
sleep 2
assert_label routing-long-editor "Rule"
tap_label routing-long-editor "Cancel"
assert_game_label routing-long-return "qa-rule-24.example.com" assert-contains
# Disclosure-only navigation; never toggle a routing switch or request a download.
capture routing-advanced-entry routing dark en
tap_label routing-advanced-entry "Advanced"
assert_label routing-advanced-main "All except RU"
capture_frame "routing-advanced"
assert_game_label routing-advanced-whitelist "Mobile internet whitelist"
assert_game_label routing-advanced-filters "Filters and network"
python3 tools/showcase-ui-assert.py emulator-showcase/routing-advanced-filters.xml absent "Block ads" | tee -a emulator-showcase/navigation.txt
tap_label routing-advanced-filters "Filters and network"
assert_game_label routing-filters-expanded "Block ads"
capture_frame "routing-filters-expanded"
assert_game_label routing-filter-help-name "Help: Filters and network"
tap_label routing-filter-help-open "Help: Filters and network"
assert_label routing-filter-help-dialog "These are common settings for all routing profiles."
capture_frame "routing-filter-help-dialog"
tap_label routing-filter-help-dismiss "Got it"
assert_label routing-filter-help-return "Filters and network"
capture routing-games-entry routing light en
tap_label routing-games-entry "Advanced"
assert_game_label routing-games-entry "Games direct"
tap_label routing-games-entry "Games direct"
assert_game_label routing-games-expanded "Valve: Steam and CS2"
capture_frame "routing-games-expanded"
capture routing-geo-entry routing dark en
tap_label routing-geo-entry "Advanced"
assert_game_label routing-geo-entry "Russia databases"
tap_label routing-geo-entry "Russia databases"
assert_game_label routing-geo-expanded "Fresh IP database for Russia"
capture routing-strategy-entry routing light en
tap_label routing-strategy-entry "Advanced"
assert_game_label routing-domain-entry "Domain strategy"
tap_label routing-domain-entry "Domain strategy"
assert_game_label routing-domain-expanded "IPIfNonMatch"
assert_game_label routing-domain-options "IPOnDemand"
assert_game_label routing-domain-options-start "AsIs"
capture_frame "routing-domain-expanded"
set_capture_font 2.0
capture routing-advanced-large-entry routing dark ru
tap_label routing-advanced-large-entry "Дополнительно"
assert_game_label routing-advanced-large "Фильтры и сеть"
capture_frame "routing-advanced-large"
set_capture_font 1.0
# Automation disclosures: keep existing assignments and permission actions reachable without enabling them.
capture settings-auto settings:auto dark en
assert_label settings-auto "Turn the VPN off on a schedule"
assert_game_label automation-network "Automatic server selection by network"
assert_game_label automation-assignments "Server assignments"
python3 tools/showcase-ui-assert.py emulator-showcase/automation-assignments.xml absent "Default Wi-Fi" | tee -a emulator-showcase/navigation.txt
tap_label automation-assignments "Server assignments"
assert_game_label automation-assignments-disabled "Enable automatic selection to edit assignments."
assert_game_label automation-wifi "Default Wi-Fi"
assert_game_label automation-open-wifi "Open Wi-Fi"
capture_frame "automation-assignments"
capture automation-wifi-rules-entry settings:auto light en
assert_game_label automation-rules "Per-network Wi-Fi rules"
tap_label automation-rules "Per-network Wi-Fi rules"
assert_game_label automation-rules-empty "There are no per-network Wi-Fi rules yet."
capture_frame "automation-wifi-rules"
# Demo setting mutations bypass the scheduler, service sync and persistence.
capture automation-schedule-entry settings:auto dark en
tap_label automation-schedule-entry "Turn the VPN off on a schedule"
assert_game_label automation-schedule-summary "Schedule settings"
tap_label automation-schedule-summary "Schedule settings"
assert_game_label automation-schedule-from "Turn off at (HH:MM)"
assert_game_label automation-schedule-to "Turn on at (HH:MM)"
capture_frame "automation-schedule"
capture automation-scenarios-entry settings:auto dark en
assert_game_label automation-scenarios-entry "Scenarios by network type"
tap_label automation-scenarios-entry "Scenarios by network type"
assert_game_label automation-scenarios-group "Scenario settings"
assert_game_label automation-scenario-mobile "Mobile network"
tap_label automation-scenario-mobile "Mobile network"
assert_game_label automation-scenario-profile "Routing profile"
capture_frame "automation-scenarios"
set_capture_font 2.0
capture automation-200 settings:auto light ru
assert_game_label automation-200 "Автовыбор сервера по сети"
assert_game_label automation-200-assignments "Назначения серверов"
set_capture_font 1.0
capture settings-connect settings:connect dark en
assert_label settings-connect "When the app opens"
assert_label settings-connect "When the phone starts"
assert_game_label connection-help-entry "Phone instructions"
python3 tools/showcase-ui-assert.py emulator-showcase/connection-help-entry.xml absent "Item names depend on the firmware version." | tee -a emulator-showcase/navigation.txt
tap_label connection-help-entry "Phone instructions"
assert_game_label connection-help-expanded "Item names depend on the firmware version."
capture_frame "connection-help"
capture connection-schedule-entry settings:connect dark en
assert_game_label connection-auto-entry "Auto-update"
tap_label connection-auto-entry "Auto-update"
assert_game_label connection-interval-entry "Update interval"
tap_label connection-interval-entry "Update interval"
assert_game_label connection-interval-expanded "Every, minutes (at least 15)"
capture_frame "connection-interval"
capture connection-monitor-entry settings:connect light en
assert_game_label connection-monitor-entry "Background monitoring"
tap_label connection-monitor-entry "Background monitoring"
assert_game_label connection-monitor-enabled "Wi-Fi only"
assert_game_label connection-monitor-interval "Check interval"
tap_label connection-monitor-interval "Check interval"
assert_game_label connection-monitor-expanded "Every, minutes (at least 15)"
capture_frame "connection-monitor"
capture connection-history-entry settings:connect dark en
assert_game_label connection-history-entry "Clear"
tap_label connection-history-entry "Clear"
assert_label connection-history-confirm "Clear measurement history?"
adb shell input keyevent 4
sleep 2
assert_game_label connection-history-cancel "Clear"
set_capture_font 2.0
capture connection-200 settings:connect light ru
assert_game_label connection-200 "При открытии приложения"
assert_game_label connection-200-monitor "Фоновый мониторинг"
set_capture_font 1.0
capture settings-network settings:network dark en
assert_label settings-network "Encrypted DNS (DoH)"
assert_label network-help-dns-name "Help: DNS"
assert_label network-help-traffic-name "Help: Traffic"
python3 tools/showcase-ui-assert.py emulator-showcase/network-help-traffic-name.xml absent "What is this?" | tee -a emulator-showcase/navigation.txt
tap_label network-help-dns-open "Help: DNS"
assert_game_label network-help-dns-dialog "DNS translates website names into addresses." assert-contains
capture_frame "network-help-dns-dialog"
tap_label network-help-dns-dismiss "Got it"
assert_label network-help-dns-return "Encrypted DNS (DoH)"
assert_game_label network-advanced "Advanced network settings"
for hidden in "MTU" "Plain DNS protocol" "DNS domain strategy" "Piece length, bytes"; do
  python3 tools/showcase-ui-assert.py emulator-showcase/network-advanced.xml absent "$hidden" | tee -a emulator-showcase/navigation.txt
done
assert_game_label network-dns-entry "Advanced DNS settings"
tap_label network-dns-entry "Advanced DNS settings"
assert_game_label network-dns-expanded "Plain DNS protocol"
assert_game_label network-dns-strategy "DNS domain strategy"
capture_frame "network-dns-expanded"
capture network-fragment-entry settings:network dark en
assert_game_label network-fragment-entry "TLS fragmentation"
tap_label network-fragment-entry "TLS fragmentation"
assert_game_label network-fragment-expanded "Bypassing blocks"
capture_frame "network-fragment-expanded"
capture network-fingerprint-entry settings:network light en
assert_game_label network-fingerprint-entry "TLS fingerprint"
tap_label network-fingerprint-entry "TLS fingerprint"
assert_game_label network-fingerprint-expanded "chrome"
capture_frame "network-fingerprint-expanded"
capture network-tunnel-entry settings:network dark en
assert_game_label network-tunnel-entry "Packet size (MTU)"
tap_label network-tunnel-entry "Packet size (MTU)"
assert_game_label network-tunnel-expanded "MTU"
capture_frame "network-tunnel-expanded"
capture network-ping-entry settings:network light en
assert_game_label network-ping-entry "Latency test"
tap_label network-ping-entry "Latency test"
assert_game_label network-ping-expanded "ICMP"
capture_frame "network-ping-expanded"
set_capture_font 2.0
capture network-200 settings:network light ru
assert_game_label network-200 "Шифрованный DNS (DoH)"
assert_label network-200-help-name "Справка: DNS"
tap_label network-200-help-open "Справка: DNS"
assert_game_label network-200-help-dialog "DNS превращает имена сайтов в адреса." assert-contains
capture_frame "network-200-help-dialog"
tap_label network-200-help-dismiss "Понятно"
assert_game_label network-200-help-return "Шифрованный DNS (DoH)"
assert_game_label network-200-advanced "Расширенные настройки сети"
set_capture_font 1.0
capture settings-help settings:help dark en
assert_label settings-help "Search help"
assert_label settings-help "Connection"
assert_label settings-help "Protection"
assert_label settings-help "Routing"
assert_label settings-help "Diagnostics"
python3 tools/showcase-ui-assert.py emulator-showcase/settings-help.xml absent "Subscription" | tee -a emulator-showcase/navigation.txt
tap_label help-connection-entry "Connection"
assert_label help-connection-expanded "Subscription"
tap_label help-subscription-entry "Subscription"
assert_game_label help-subscription-expanded 'A link the app uses to get the list of servers from your VPN service and keep it updated. It is issued in the service'\''s bot or personal account.' assert-contains
capture_frame "help-expanded"
tap_label help-subscription-collapse "Subscription"
tap_label help-connection-collapse "Connection"
assert_label help-collapsed "Protection"
tap_label help-search-entry "Search help"
adb shell input text DNS
adb shell input keyevent 4
sleep 2
assert_game_label help-search-results "DNS and DoH"
tap_label help-dns-entry "DNS and DoH"
assert_game_label help-dns-expanded 'DNS turns a site name into an address. DoH encrypts these requests, so they cannot be spied on or tampered with along the way.' assert-contains
capture_frame "help-search"
tap_label help-clear-entry "Clear search"
assert_label help-search-cleared "Connection"
tap_label help-empty-entry "Search help"
adb shell input text unmatched-fixture
adb shell input keyevent 4
sleep 2
assert_label help-empty "No results found"
tap_label help-empty-reset "Reset search"
assert_label help-reset "Connection"
tap_label help-shield-category-en "Protection"
assert_game_label help-shield-topic-en "Privacy Shield"
tap_label help-shield-topic-en "Privacy Shield"
assert_game_label help-shield-copy-en 'Shows settings and network check results and recommendations. This is not a protection level.' assert-contains
capture_frame help-shield-copy-en
set_capture_font 2.0
capture help-200 settings:help light ru
assert_game_label help-200 "Поиск по справке"
assert_game_label help-200-diagnostics "Диагностика"
set_capture_font 1.0
capture help-shield-ru-entry settings:help light ru
tap_label help-shield-category-ru "Защита"
assert_game_label help-shield-topic-ru "Щит приватности"
tap_label help-shield-topic-ru "Щит приватности"
assert_game_label help-shield-copy-ru 'Показывает результаты проверок настроек и сети и рекомендации. Это не оценка уровня защиты.' assert-contains
capture_frame help-shield-copy-ru
capture settings-about settings:about dark en
assert_label settings-about "Vitrum"
assert_label settings-about "Report a problem"
assert_label settings-about "Source code"
assert_label settings-about "Licenses and credits"
assert_label settings-about "Privacy"
assert_label settings-about "App signature"
for hidden in "Certificate SHA-256" "Xray-core" "Services the app uses" "Credits"; do
  python3 tools/showcase-ui-assert.py emulator-showcase/settings-about.xml absent "$hidden" | tee -a emulator-showcase/navigation.txt
done
tap_label about-report-entry "Report a problem"
assert_label about-report-dialog "Problem report"
adb shell input keyevent 4
sleep 2
assert_label about-report-return "Source code"
tap_label about-source-entry "Source code"
assert_label about-source-confirm "Open GitHub?"
adb shell input keyevent 4
sleep 2
assert_label about-source-return "Licenses and credits"
tap_label about-signature-entry "App signature"
assert_game_label about-signature-expanded "Certificate SHA-256"
assert_game_label about-signature-copy "Copy the fingerprint"
capture_frame "about-signature"
capture about-licenses-entry settings:about dark en
tap_label about-license-entry "Licenses and credits"
assert_game_label about-app-license "App license"
tap_label about-app-license-open "App license"
assert_label about-license-text "GPL-3.0-only"
adb shell input keyevent 4
sleep 2
assert_game_label about-component "Xray-core"
tap_label about-component-open "Xray-core"
assert_label about-component-dialog "Full text"
tap_label about-component-text "Full text"
assert_label about-component-license "MPL-2.0"
adb shell input keyevent 4
sleep 2
capture about-privacy-entry settings:about light en
tap_label about-privacy-open "Privacy"
assert_game_label about-services "Services the app uses"
capture_frame "about-privacy"
set_capture_font 2.0
capture about-200 settings:about light ru
assert_game_label about-200-source "Исходный код"
assert_game_label about-200-licenses "Лицензии и благодарности"
set_capture_font 1.0
# Diagnostics disclosure navigation only: no diagnostic request, log mutation or measurement.
capture diagnostics-compact settings:diagnostics dark en
assert_label diagnostics-compact "Why it does not connect"
assert_game_label diagnostics-speed-settings "Speed test settings"
python3 tools/showcase-ui-assert.py emulator-showcase/diagnostics-speed-settings.xml absent "Test file address (http)" | tee -a emulator-showcase/navigation.txt
tap_label diagnostics-speed-settings "Speed test settings"
assert_game_label diagnostics-speed-expanded "Test file address (http)"
capture_frame "diagnostics-speed-expanded"
capture diagnostics-log-entry settings:diagnostics light en
assert_game_label diagnostics-log-level "Log level"
tap_label diagnostics-log-level "Log level"
assert_game_label diagnostics-log-options "debug"
capture_frame "diagnostics-log-expanded"
capture diagnostics-clear-entry settings:diagnostics light en
assert_game_label diagnostics-clear-entry "Clear the Xray log"
tap_label diagnostics-clear-entry "Clear the Xray log"
assert_label diagnostics-clear-confirm "Cancel"
tap_label diagnostics-clear-confirm "Cancel"
assert_game_label diagnostics-clear-return "Clear the Xray log"
# Protection: presentation-only navigation. Do not change kill switch, app lock or screen privacy.
capture protection-compact settings:protect dark en
assert_label protection-compact "Kill switch"
assert_game_label protection-system "System always-on VPN"
assert_game_label protection-shield "Privacy Shield"
assert_game_label protection-shield-copy-en "Settings and network checks, recommendations"
python3 tools/showcase-ui-assert.py emulator-showcase/protection-shield-copy-en.xml absent "A protection score and tips on how to strengthen it" | tee -a emulator-showcase/navigation.txt
capture_frame protection-shield-copy-en
assert_game_label protection-privacy "Privacy details"
tap_label protection-privacy "Privacy details"
assert_game_label protection-privacy-open "App lock"
capture_frame "protection-privacy-open"
capture protection-stability-entry settings:protect light en
assert_game_label protection-stability "Advanced connection settings"
python3 tools/showcase-ui-assert.py emulator-showcase/protection-stability.xml absent "Restart Xray for Hysteria2" | tee -a emulator-showcase/navigation.txt
tap_label protection-stability "Advanced connection settings"
assert_game_label protection-stability-open "Restart Xray for Hysteria2"
assert_game_label protection-stability-switch "Server auto-switching"
capture_frame "protection-stability-open"
set_capture_font 2.0
capture protection-200 settings:protect dark ru
assert_game_label protection-200 "Kill switch"
assert_game_label protection-200-system "Системный постоянный VPN"
set_capture_font 1.0
capture protection-shield-ru-entry settings:protect light ru
assert_game_label protection-shield-copy-ru "Проверки настроек и сети, рекомендации"
python3 tools/showcase-ui-assert.py emulator-showcase/protection-shield-copy-ru.xml absent "Оценка защиты и советы, как её усилить" | tee -a emulator-showcase/navigation.txt
capture_frame protection-shield-copy-ru
capture settings-protection settings:protect light en
assert_game_label settings-protection-data "Open data management"
tap_label settings-protection-data-entry "Open data management"
assert_label settings-protection-data-destination "Save backup"
adb shell input keyevent 4
sleep 2
assert_label settings-protection-return "Protection"
adb shell input keyevent 4
sleep 2
assert_label nav-protection-hub "Search settings"
adb shell input keyevent 4
sleep 2
assert_label nav-protection-home "Connect"
# V63 recovery chronology uses only typed synthetic observations, never a live VPN.
capture recovery-entry journal-recovery dark en
tap_label recovery-events "VPN events"
assert_game_label recovery-title "VPN recovery timeline"
assert_game_label recovery-rollback "Previous route replied to the probe"
assert_game_label recovery-duration "3000 ms"
capture_frame recovery-timeline
assert_game_label recovery-network "Network change observed; access not verified"
assert_game_label recovery-process "Process started; access not verified"
assert_game_label recovery-raw "All VPN events"
capture recovery-ru-entry journal-recovery light ru
tap_label recovery-ru-events "События VPN"
assert_game_label recovery-ru-title "Хронология восстановления VPN"
assert_game_label recovery-ru-rollback "Прежний маршрут ответил на проверку"
capture_frame recovery-timeline-ru
capture navigation-home home dark en
# Same verified route, three repetitions in the already running debug emulator.
for perf_sample in 1 2 3; do
  python3 tools/showcase-performance-qa.py begin --folder emulator-showcase/performance --sample "$perf_sample" --apk app/build/outputs/apk/debug/app-debug.apk
  prefix=nav
  if [[ "$perf_sample" != 1 ]]; then prefix="perf-$perf_sample-nav"; fi
  tap_label "$prefix-home" Servers
  assert_label "$prefix-servers" "Search by name"
  tap_label "$prefix-servers-before-routes" Routes
  assert_label "$prefix-routes" Rules
  tap_label "$prefix-routes-before-settings" Settings
  assert_label "$prefix-settings" "Search settings"
  adb shell input keyevent 4
  sleep 2
  assert_label "$prefix-back" Connect
  adb shell pidof app.rayclient >/dev/null
  python3 tools/showcase-performance-qa.py end --folder emulator-showcase/performance --sample "$perf_sample"
done
python3 tools/showcase-performance-qa.py background --folder emulator-showcase/performance
assert_label perf-background-return Connect
adb logcat -d -b crash -v threadtime > emulator-showcase/navigation-crash.txt
! grep -Eq 'Process: app\.rayclient|FATAL EXCEPTION.*app\.rayclient' emulator-showcase/navigation-crash.txt


python3 - <<'PY'
import hashlib
from pathlib import Path
import struct

folder = Path("emulator-showcase/captures")
paths = [folder / f"{name}-android13-demo.png" for name in
         ["home", "servers", "routing", "shield", "settings", "game", "home-connected", "home-empty", "home-connecting", "home-switching", "home-blocked", "home-error", "home-selecting", "home-unselected", "home-width-320", "home-width-360", "home-width-411", "home-width-600", "home-320-130", "catalog-country-before", "catalog-country-menu", "catalog-country-filtered", "catalog-country-large", "catalog-empty", "catalog-filter-empty", "catalog-offline", "catalog-busy", "catalog-quality", "catalog-quality-light", "catalog-quality-unknown", "game-results", "game-comparison", "game-settings-expanded", "game-partial", "game-busy", "game-empty", "game-live", "game-200", "diagnostics", "diagnostics-compact", "diagnostics-speed-expanded", "diagnostics-log-expanded", "routing-large", "settings-large", "home-200", "servers-200", "shield-200", "routing-200", "settings-200", "routing-apps", "routing-app-picker", "routing-app-preview", "routing-rules-compact", "routing-rules-expanded", "routing-rules-200", "routing-advanced", "routing-filters-expanded", "routing-games-expanded", "routing-domain-expanded", "routing-advanced-large", "settings-auto", "automation-assignments", "automation-wifi-rules", "automation-schedule", "automation-scenarios", "automation-200", "settings-connect", "connection-help", "connection-interval", "connection-monitor", "connection-200", "settings-network", "network-dns-expanded", "network-fragment-expanded", "network-fingerprint-expanded", "network-tunnel-expanded", "network-ping-expanded", "network-200", "settings-help", "help-expanded", "help-search", "help-200", "protection-compact", "protection-privacy-open", "protection-stability-open", "protection-200", "settings-about", "about-signature", "about-privacy", "about-200", "settings-service", "settings-custom", "settings-service-memory", "settings-service-200", "appearance-dark", "appearance-light", "appearance-200", "traffic-limit-expanded", "data-compact", "data-expanded", "data-200", "settings-search", "settings-search-empty", "settings-traffic", "traffic-today", "traffic-empty", "traffic-200", "shield-history", "settings-diagnostics-200"]]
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
