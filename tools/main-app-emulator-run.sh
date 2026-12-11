#!/usr/bin/env bash
set -euo pipefail
# This is run inside the emulator runner as ONE bash process, preserving local variables.
# x86_64 is UI only: no production ARM64 Xray or VPN/TUN checks.
sed -i 's/abiFilters += listOf("arm64-v8a")/abiFilters += listOf("x86_64")/' app/build.gradle.kts
SDK="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
MANAGER="$(find "$SDK/cmdline-tools" -maxdepth 3 -type f -name sdkmanager | head -n 1)"
test -n "$MANAGER" || { echo "::error::Android sdkmanager missing in $SDK"; exit 1; }
"$MANAGER" "platforms;android-37.0" "build-tools;37.0.0"
# Include the same verified GeoIP/GeoSite/whitelist assets as the production build.
tools/FETCH_BINARIES.sh --linux
# Avoid compiling three large variants simultaneously against one Kotlin heap.
# Separate invocations release compiler state; cap workers and use a bounded in-process heap.
build_variant() {
  ./gradlew "$@" -PvitrumReleaseBackend=c -Pkotlin.compiler.execution.strategy=in-process \
    '-Dorg.gradle.jvmargs=-Xmx2560m -Dfile.encoding=UTF-8' --max-workers=1 --no-parallel --no-daemon --console=plain
}
build_variant :app:assembleDebug
build_variant :app:assembleRelease
bash tools/main-app-startup-smoke.sh
build_variant :app:assembleClone :app:assembleCloneAndroidTest
bash tools/backup-reliability-emulator.sh
