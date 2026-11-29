#!/usr/bin/env bash
# Fail closed on an API error or any existing release (including a draft).
set -euo pipefail
tag="${1:?release tag}"
[[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || exit 2
tags="$(gh api --paginate "repos/${GITHUB_REPOSITORY:?}/releases?per_page=100" --jq '.[].tag_name')"
if grep -Fxq -- "$tag" <<< "$tags"; then
  echo "::error::Release already exists; promotion must not rebuild or overwrite assets"
  exit 1
fi
