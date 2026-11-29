#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
sha=1111111111111111111111111111111111111111
other=2222222222222222222222222222222222222222
printf debug > "$tmp/debug.apk"
printf release > "$tmp/release.apk"
check() { bash "$ROOT/tools/release-artifacts.sh" "$1" "$2" "$tmp/debug.apk" "$tmp/release.apk" "$tmp/manifest"; }
check create "$sha"
check verify "$sha"
if check verify "$other"; then echo "Wrong SHA accepted"; exit 1; fi
printf changed >> "$tmp/debug.apk"
if check verify "$sha"; then echo "Changed APK accepted"; exit 1; fi
printf debug > "$tmp/debug.apk"
printf changed >> "$tmp/release.apk"
if check verify "$sha"; then echo "Changed release accepted"; exit 1; fi
printf release > "$tmp/release.apk"
check verify "$sha"
# A missing or empty APK must fail in both modes.
for file in debug release; do
  for condition in missing empty; do
    cp "$tmp/$file.apk" "$tmp/saved.apk"
    if [[ "$condition" == missing ]]; then rm "$tmp/$file.apk"; else : > "$tmp/$file.apk"; fi
    if check create "$sha"; then echo "$condition $file APK accepted"; exit 1; fi
    if check verify "$sha"; then echo "$condition $file APK verified"; exit 1; fi
    mv "$tmp/saved.apk" "$tmp/$file.apk"
  done
done
check create "$sha"
check verify "$sha"
# Test existing release rejection, successful empty result and API failure without contacting GitHub.
mkdir "$tmp/bin"
cat > "$tmp/bin/gh" <<'STUB'
#!/usr/bin/env bash
case "${MODE:?}" in
  existing) printf 'v2.1.1\nv2.1.2\n' ;;
  absent) printf 'v2.1.1\n' ;;
  fail) exit 7 ;;
esac
STUB
chmod +x "$tmp/bin/gh"
export PATH="$tmp/bin:$PATH" GITHUB_REPOSITORY=test/repo
MODE=absent bash "$ROOT/tools/assert-new-release.sh" v2.1.2
if MODE=existing bash "$ROOT/tools/assert-new-release.sh" v2.1.2; then exit 1; fi
if MODE=fail bash "$ROOT/tools/assert-new-release.sh" v2.1.2; then exit 1; fi
echo "Release guards: PASS"
