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
# Same explicit main activity as tools/main-app-startup-smoke.sh.
adb shell am start -W -n app.rayclient/.MainActivity
# A process ID alone is not evidence that the activity owns the screen.
# Require two consecutive focused-window observations before starting Maestro.
focused=0
for i in {1..30}; do
  focus="$(adb shell dumpsys window | grep 'mCurrentFocus=' | head -1 || true)"
  if [[ "$focus" == *app.rayclient/* ]]; then
    focused=$((focused + 1))
    if [[ "$focused" -ge 2 ]]; then break; fi
  else
    focused=0
  fi
  sleep 2
done
printf '%s\n' "$focus" > evidence/foreground.txt
if [[ "$focused" -lt 2 ]] || ! adb shell pidof app.rayclient; then
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -2 || true
  adb logcat -d -b crash | grep -E 'Exception|Error|app.rayclient' | head -40 || true
  echo 'Vitrum did not acquire foreground focus' >&2
  exit 1
fi
adb shell uiautomator dump /sdcard/before.xml
adb exec-out cat /sdcard/before.xml > evidence/before.xml
if ! timeout 300 maestro test --format JUNIT --output evidence/maestro.xml .maestro/navigation.yaml; then
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -2 || true
  adb shell uiautomator dump /sdcard/qa.xml && adb exec-out cat /sdcard/qa.xml > evidence/hierarchy.xml || true
  exit 1
fi
adb shell pidof "$pkg" >/dev/null
python3 .maestro/verify.py evidence/maestro.xml
