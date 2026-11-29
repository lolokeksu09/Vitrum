#!/usr/bin/env bash
# Bind two exact APK files to a source commit; never trust names from a downloaded manifest.
set -euo pipefail
mode="${1:?create or verify}"
sha="${2:?source SHA}"
debug="${3:?debug APK}"
release="${4:?release APK}"
manifest="${5:?manifest}"
[[ "$sha" =~ ^[0-9a-f]{40}$ ]] || { echo "Invalid source SHA" >&2; exit 1; }
test -s "$debug" && test -s "$release"
emit() {
  printf 'source=%s\n' "$sha"
  printf 'debug=%s\n' "$(sha256sum "$debug" | cut -d' ' -f1)"
  printf 'release=%s\n' "$(sha256sum "$release" | cut -d' ' -f1)"
}
case "$mode" in
  create) emit > "$manifest" ;;
  verify) emit | cmp - "$manifest" ;;
  *) echo "Invalid mode" >&2; exit 2 ;;
esac
