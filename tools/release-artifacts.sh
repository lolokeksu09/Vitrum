#!/usr/bin/env bash
# Bind two exact APK files to a source commit; never trust names from a downloaded manifest.
set -euo pipefail
mode="${1:?create or verify}"
sha="${2:?source SHA}"
debug="${3:?debug APK}"
release="${4:?release APK}"
manifest="${5:?manifest}"
[[ "$sha" =~ ^[0-9a-f]{40}$ ]] || { echo "Invalid source SHA" >&2; exit 1; }
test -s "$debug"
test -s "$release"
emit() {
  local debug_hash release_hash
  debug_hash="$(sha256sum "$debug" | cut -d' ' -f1)" || return 1
  release_hash="$(sha256sum "$release" | cut -d' ' -f1)" || return 1
  [[ "$debug_hash" =~ ^[0-9a-f]{64}$ && "$release_hash" =~ ^[0-9a-f]{64}$ ]] || return 1
  printf 'source=%s\ndebug=%s\nrelease=%s\n' "$sha" "$debug_hash" "$release_hash"
}
case "$mode" in
  create) emit > "$manifest" ;;
  verify) emit | cmp - "$manifest" ;;
  *) echo "Invalid mode" >&2; exit 2 ;;
esac
