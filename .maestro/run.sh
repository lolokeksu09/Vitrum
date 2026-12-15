#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || exit 2
test -c /dev/kvm
if [[ "${RUNNER_ENVIRONMENT:-}" == github-hosted && "${GITHUB_ACTIONS:-}" == true ]]; then
  sudo rm -rf -- /usr/share/dotnet /opt/ghc /usr/local/.ghcup
fi
sudo setfacl -m "u:$(id -un):rw" /dev/kvm || sudo chown "$(id -u)" /dev/kvm
image='system-images;android-33;google_apis;x86_64'
sdkmanager --install emulator platform-tools "$image"
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
avdmanager create avd -f -n ventry -p "$ANDROID_AVD_HOME/ventry.avd" -k "$image" --device pixel_5 <<<no
test -s "$ANDROID_AVD_HOME/ventry.avd/config.ini"
if [[ ! -s "$ANDROID_AVD_HOME/ventry.ini" ]]; then
  printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-33\n' "$ANDROID_AVD_HOME/ventry.avd" >"$ANDROID_AVD_HOME/ventry.ini"
fi
emulator -list-avds | grep -Fx ventry
sed -i '/^disk.dataPartition.size[ =]/d' "$ANDROID_AVD_HOME/ventry.avd/config.ini"
echo 'disk.dataPartition.size=1536M' >>"$ANDROID_AVD_HOME/ventry.avd/config.ini"
df -h "$ANDROID_AVD_HOME"
echo 'AVD_READY'
emulator -avd ventry -partition-size 1536 -no-metrics -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader -cores 2 -memory 2048 -camera-back none -camera-front none >"$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for i in {1..80}; do
  kill -0 "$pid" || { tail -40 "$RUNNER_TEMP/emulator.log"; exit 1; }
  if timeout 4 adb shell getprop sys.boot_completed 2>/dev/null | grep -q 1; then break; fi
  sleep 3
done
test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1
echo 'ANDROID_READY'
# Provision only the disposable GitHub-hosted emulator. A delayed Google SDK
# setup activity can otherwise steal focus from Vitrum after am start succeeds.
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 33
adb shell settings put global device_provisioned 1
adb shell settings --user 0 put secure user_setup_complete 1
if adb shell pm path com.google.android.sdksetup | grep -q '^package:'; then
  adb shell am force-stop --user 0 com.google.android.sdksetup
  adb shell pm disable-user --user 0 com.google.android.sdksetup
  adb shell pm list packages -d --user 0 | tr -d '\r' | grep -Fx 'package:com.google.android.sdksetup'
fi
test "$(adb shell settings get global device_provisioned | tr -d '\r')" = 1
test "$(adb shell settings --user 0 get secure user_setup_complete | tr -d '\r')" = 1
adb shell input keyevent 82
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global "$k" 0; done
adb shell wm size 720x1440
adb shell wm density 300
adb install "$RUNNER_TEMP/fixture.apk"
pkg=app.rayclient
adb shell dumpsys package "$pkg" | grep 'versionName=' >evidence/version.txt
maestro --version
# Only the isolated, provisioned Android 13 emulator reaches this block.
# A successful am start is not proof of focus: main run 49480504202
# reported Status: ok but NexusLauncher became focused before Maestro started.
# Wake/dismiss keyguard and stabilize the launcher before attempting entry.
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell input keyevent KEYCODE_HOME
launcher="$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr -d '\r' | tail -1)"
[[ "$launcher" =~ ^[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+$ ]]
launcher_pkg="${launcher%%/*}"
[[ "$launcher_pkg" != "$pkg" ]]
mkdir -p evidence
: > evidence/foreground-attempts.txt
capture_launch_failure() {
  adb shell dumpsys window windows > evidence/failure-window.txt 2>&1 || true
  adb shell dumpsys activity activities > evidence/failure-activities.txt 2>&1 || true
  adb shell dumpsys activity processes > evidence/failure-processes.txt 2>&1 || true
  adb shell pidof "$pkg" > evidence/failure-pid.txt 2>&1 || true
  adb logcat -d -b crash -v threadtime > evidence/failure-crash.txt 2>&1 || true
  adb logcat -d -v threadtime -t 350 > evidence/failure-logcat.txt 2>&1 || true
  adb exec-out screencap -p > evidence/failure-screen.png || true
  adb shell uiautomator dump /sdcard/launch-failure.xml >/dev/null 2>&1 &&
    adb exec-out cat /sdcard/launch-failure.xml > evidence/failure-hierarchy.xml || true
}
fail_launch() {
  capture_launch_failure
  echo "$1" >&2
  exit 1
}
# Extract an actual package component from the focused window, not merely a
# running process or mFocusedApp (which may be stale while mCurrentFocus=null).
focused_package() {
  sed -nE 's/.*[[:space:]]([A-Za-z0-9_.]+)\/[A-Za-z0-9_.$]+([[:space:]\}].*|$)/\1/p' <<<"$1"
}
# Test both observed failure forms, and avoid accepting a similarly named app.
[[ "$(focused_package 'mCurrentFocus=Window{a u0 app.rayclient/app.rayclient.MainActivity}')" == "$pkg" ]]
[[ -z "$(focused_package 'mCurrentFocus=null')" ]]
[[ "$(focused_package 'mCurrentFocus=Window{a u0 com.google.android.apps.nexuslauncher/.NexusLauncherActivity}')" == com.google.android.apps.nexuslauncher ]]
[[ "$(focused_package 'mCurrentFocus=Window{a u0 app.rayclient.fake/.MainActivity}')" != "$pkg" ]]
launcher_ready=0
for i in {1..15}; do
  focus="$(adb shell dumpsys window | grep 'mCurrentFocus=' | head -1 || true)"
  if [[ "$(focused_package "$focus")" == "$launcher_pkg" ]]; then
    launcher_ready=$((launcher_ready + 1))
    if [[ "$launcher_ready" -ge 2 ]]; then break; fi
  else
    launcher_ready=0
  fi
  sleep 2
done
[[ "$launcher_ready" -ge 2 ]] || fail_launch 'Launcher not stable before app launch'
# Never clear a crash buffer or retry a crashed/dead app to obtain a green result.
# Allow at most three explicit starts without force-stop, data clearing or
# skipping the original Maestro navigation. Retry only after launcher takeover.
focused=0
original_pid=""
for attempt in {1..3}; do
  if ! timeout 60 adb shell am start -W -n "$pkg/.MainActivity" >"evidence/launch-$attempt.txt" 2>&1; then
    fail_launch 'am start failed'
  fi
  grep -Eq '^Status:[[:space:]]+ok[[:space:]]*$' "evidence/launch-$attempt.txt" ||
    fail_launch 'Android did not report a successful launch'
  focused=0
  for i in {1..15}; do
    crash="$(adb logcat -d -b crash -v threadtime)"
    if grep -Eq 'FATAL EXCEPTION|Fatal signal' <<<"$crash"; then fail_launch 'Fatal event in emulator crash buffer'; fi
    current_pid="$(adb shell pidof "$pkg" | tr -d '\r' || true)"
    [[ -n "$current_pid" ]] || fail_launch 'Vitrum process missing after launch'
    if [[ -z "$original_pid" ]]; then original_pid="$current_pid"; fi
    [[ "$current_pid" == "$original_pid" ]] || fail_launch 'Vitrum process replaced during focus acquisition'
    focus="$(adb shell dumpsys window | grep 'mCurrentFocus=' | head -1 || true)"
    owner="$(focused_package "$focus")"
    printf 'attempt=%s observation=%s pid=%s %s\n' "$attempt" "$i" "$current_pid" "$focus" >> evidence/foreground-attempts.txt
    if [[ "$owner" == "$pkg" ]]; then
      focused=$((focused + 1))
      if [[ "$focused" -ge 2 ]]; then break; fi
    else
      focused=0
    fi
    sleep 2
  done
  if [[ "$focused" -ge 2 ]]; then break; fi
  # Do not steal focus from an unexpected activity. mCurrentFocus may be null
  # during a transition: require the known launcher as the focused app then.
  focused_app="$(adb shell dumpsys window | grep 'mFocusedApp=' | head -1 || true)"
  if [[ "$owner" != "$launcher_pkg" && ( -n "$owner" || "$(focused_package "$focused_app")" != "$launcher_pkg" ) ]]; then
    fail_launch 'Unexpected foreground owner; refusing relaunch'
  fi
  echo "Launcher retained focus after attempt $attempt; retrying explicit launch"
done
printf '%s\n' "$focus" > evidence/foreground.txt
[[ "$focused" -ge 2 ]] || fail_launch 'Vitrum did not acquire foreground focus'
adb shell uiautomator dump /sdcard/before.xml
adb exec-out cat /sdcard/before.xml > evidence/before.xml
if ! timeout 300 maestro test --format JUNIT --output evidence/maestro.xml .maestro/navigation.yaml; then
  capture_launch_failure
  exit 1
fi
final_pid="$(adb shell pidof "$pkg" | tr -d '\r' || true)"
[[ "$final_pid" == "$original_pid" ]] || fail_launch 'Vitrum process changed during navigation'
crash="$(adb logcat -d -b crash -v threadtime)"
if grep -Eq 'FATAL EXCEPTION|Fatal signal' <<<"$crash"; then fail_launch 'Fatal event during Maestro navigation'; fi
python3 .maestro/verify.py evidence/maestro.xml
