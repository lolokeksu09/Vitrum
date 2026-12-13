#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
mkdir -p evidence
sdkmanager "platforms;android-37.0" "build-tools;37.0.0"
# UI-only fixture in the disposable checkout. Release and repository sources stay ARM64.
cp app/build.gradle.kts "$RUNNER_TEMP/arm64.gradle.kts"
trap 'cp "$RUNNER_TEMP/arm64.gradle.kts" app/build.gradle.kts' EXIT
python3 - <<'ABI'
from pathlib import Path
p=Path('app/build.gradle.kts')
src=p.read_text()
needle='abiFilters += listOf("arm64-v8a")'
if src.count(needle)!=1: raise SystemExit('Unexpected ABI configuration')
p.write_text(src.replace(needle,'abiFilters += listOf("x86_64")'))
ABI
echo 'UI-only x86_64 debug. No VPN traffic or ARM64 validation.' >evidence/scope.txt
bash tools/FETCH_BINARIES.sh
bash ./gradlew :app:assembleDebug --no-daemon --build-cache --console=plain
apks=(app/build/outputs/apk/debug/*.apk)
test "${#apks[@]}" -eq 1
cp "${apks[0]}" "$RUNNER_TEMP/fixture.apk"
echo "$GITHUB_SHA" > evidence/inputs.txt
sha256sum "$RUNNER_TEMP/fixture.apk" .maestro/navigation.yaml >> evidence/inputs.txt
