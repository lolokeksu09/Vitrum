#!/usr/bin/env bash
# Shared setup for ARM64 Rust runtime. Do not fetch unpinned toolchain versions.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
NDK="$SDK/ndk/27.2.12479018"
if [ ! -x "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang" ]; then
  MANAGER="$(find "$SDK/cmdline-tools" -maxdepth 3 -type f -name sdkmanager | head -n 1)"
  test -n "$MANAGER"
  "$MANAGER" "ndk;27.2.12479018"
fi
test -x "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
rustup toolchain install 1.85.1 --profile minimal
rustup target add aarch64-linux-android --toolchain 1.85.1
rustup override set 1.85.1
if [ -n "${GITHUB_ENV:-}" ]; then printf 'ANDROID_NDK_HOME=%s\n' "$NDK" >> "$GITHUB_ENV"; fi
