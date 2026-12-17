#!/usr/bin/env bash
set -euo pipefail
# No real package or pre-existing clone is ever replaced.
[[ "${CI:-}" == "true" ]] || { echo "::error::Backup reliability requires isolated CI"; exit 1; }
mapfile -t devices < <(adb devices | awk 'NR > 1 && NF {print $1 " " $2}')
[[ "${#devices[@]}" == 1 && "${devices[0]}" =~ ^emulator-[0-9]+[[:space:]]device$ ]]
[[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 33 ]]
[[ "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" == x86_64 ]]
for package in app.rayclient.clone app.rayclient.clone.test; do
  if [[ -n "$(adb shell pm path "$package" | tr -d '\r')" ]]; then
    echo "::error::Refusing existing package $package"
    exit 1
  fi
done
mkdir -p emulator-report/backup-reliability
out=emulator-report/backup-reliability
apk=app/build/outputs/apk/clone/app-clone.apk
test_apk=app/build/outputs/apk/androidTest/clone/app-clone-androidTest.apk
test -s "$apk" && test -s "$test_apk"
{
  echo "Source: $(git rev-parse HEAD)"
  echo "Tree: $(git rev-parse HEAD^{tree})"
  echo "Actions run: $GITHUB_RUN_ID attempt $GITHUB_RUN_ATTEMPT"
  echo "Android 13 x86_64; fresh synthetic Clone only"
  sha256sum "$apk" "$test_apk"
} > "$out/identity.txt"
adb install "$apk"
adb install "$test_apk"
for phase in saveSettingsAndCatalog exportRejectAndRestore verifyRestoredAfterRestart; do
  adb shell am force-stop app.rayclient.clone
  adb shell am instrument -w -r -e backupReliability true \
    -e class "app.rayclient.BackupReliabilityDeviceTest#$phase" \
    app.rayclient.clone.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "$out/$phase.txt"
  grep -Eq '^OK \(1 test\)' "$out/$phase.txt"
  grep -Eq '^INSTRUMENTATION_CODE: -1[[:space:]]*$' "$out/$phase.txt"
  if grep -Eq 'INSTRUMENTATION_STATUS_CODE: -[234]|FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/$phase.txt"; then
    echo "::error::Backup reliability phase failed or skipped: $phase"
    exit 1
  fi
done
echo "PASS: three separate instrumentation processes; encrypted backup, rejected invalid input, restore and restart verified" | tee "$out/result.txt"

# Reuse this synthetic Clone only after the existing backup acceptance has passed.
# Each invocation starts a different process; never run against the main package.
out=emulator-report/recovery-draft-acceptance
mkdir -p "$out"
cp emulator-report/backup-reliability/identity.txt "$out/identity.txt"
for phase in saveOptInHistory restoreAndClearHistory verifyClearAndDisable verifyDisableAndRoutingDraft verifyDraftAfterRestart; do
  adb shell am force-stop app.rayclient.clone
  adb shell am instrument -w -r -e recoveryDraftAcceptance true \
    -e class "app.rayclient.RecoveryDraftDeviceTest#$phase" \
    app.rayclient.clone.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "$out/$phase.txt"
  grep -Eq '^OK \(1 test\)' "$out/$phase.txt"
  grep -Eq '^INSTRUMENTATION_CODE: -1[[:space:]]*$' "$out/$phase.txt"
  if grep -Eq 'INSTRUMENTATION_STATUS_CODE: -[234]|FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/$phase.txt"; then
    echo "::error::Recovery/draft acceptance failed or skipped: $phase"
    exit 1
  fi
done
echo "PASS: archive opt-in, restart, clear, disable, backup exclusion, detached routing preview, explicit apply and stale rejection" | tee "$out/result.txt"
