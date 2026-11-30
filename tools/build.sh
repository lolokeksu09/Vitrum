#!/bin/bash
# Background main-app build. done contains the exact aggregate exit code.
set -uo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT=/tmp/vitrum-build
mkdir -p "$OUT"
case "${1:-all}" in tests|debug|release|all) ;; *) echo "Usage: tools/build.sh tests|debug|release|all" >&2; exit 2;; esac
if [ "${VITRUM_BG:-}" != 1 ]; then
  rm -f "$OUT/done"
  VITRUM_BG=1 setsid nohup "$0" "$@" >/dev/null 2>&1 </dev/null &
  echo "Запущено в фоне: $OUT (done содержит exit=N)"
  exit 0
fi
cd "$ROOT" || exit 1
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
status=0
run() {
  local name="$1" rc=0
  shift
  ./gradlew "$@" --no-daemon --console=plain > "$OUT/$name.log" 2>&1 || rc=$?
  printf 'exit=%s\n' "$rc" >> "$OUT/$name.log"
  if [ "$status" -eq 0 ]; then status="$rc"; fi
  return "$rc"
}
case "${1:-all}" in
  tests) run tests :app:testCloneUnitTest :app:assembleClone :app:assembleCloneAndroidTest ;;
  debug) run debug :app:assembleDebug ;;
  release) bash tools/setup-rust-android.sh && bash tools/build-rust-candidate.sh && run release :app:assembleRelease || status=$? ;;
  all) run tests :app:testCloneUnitTest :app:assembleClone :app:assembleCloneAndroidTest :app:assembleDebug && { bash tools/setup-rust-android.sh && bash tools/build-rust-candidate.sh && run release :app:assembleRelease || status=$?; } ;;
esac
printf 'exit=%s\n' "$status" > "$OUT/done"
exit "$status"
