#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}/ndk/27.2.12479018}"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$BIN/aarch64-linux-android26-clang"
test -x "$CC"
OUT="$ROOT/app/build/rust-candidate/jniLibs/arm64-v8a"
TARGET="$ROOT/app/build/rust-candidate/cargo"
mkdir -p "$OUT"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-soname,libvitrum_process.so -C link-arg=-Wl,-z,max-page-size=16384"
cargo build --manifest-path "$ROOT/native/vitrum-process/Cargo.toml" --locked --release --target aarch64-linux-android --target-dir "$TARGET"
cp "$TARGET/aarch64-linux-android/release/libvitrum_process.so" "$OUT/"
"$CC" -shared -fPIC -Wall -Wextra -Werror -Wl,-z,defs -Wl,-z,max-page-size=16384 -Wl,-soname,libspawn_rust_jni.so \
  "$ROOT/native/vitrum-process/jni/bridge.c" -L"$OUT" -lvitrum_process -o "$OUT/libspawn_rust_jni.so"
for lib in libvitrum_process.so libspawn_rust_jni.so; do
  header="$("$BIN/llvm-readelf" -h "$OUT/$lib")"
  grep -q AArch64 <<< "$header"
  "$BIN/llvm-readelf" -lW "$OUT/$lib" | awk '$1 == "LOAD" { seen++; if ($NF != "0x4000" && $NF != "0x10000") bad=1 } END { exit (!seen || bad) }'
done
dynamic="$("$BIN/llvm-readelf" -d "$OUT/libspawn_rust_jni.so")"
grep -q 'libvitrum_process.so' <<< "$dynamic"
symbols="$("$BIN/llvm-nm" -D --defined-only "$OUT/libspawn_rust_jni.so")"
for name in spawn alive stop; do
  grep -q "Java_app_rayclient_RustNativeCandidate_$name$" <<< "$symbols"
done
(cd "$OUT" && sha256sum libvitrum_process.so libspawn_rust_jni.so > SHA256SUMS)
# Test-only PIE executable, packaged solely in the instrumented Rust Clone.
FIXTURE="$ROOT/app/build/rust-device-fixture/jniLibs/arm64-v8a"
mkdir -p "$FIXTURE"
"$CC" -fPIE -pie -Wall -Wextra -Werror -Wl,-z,max-page-size=16384 \
  "$ROOT/native/vitrum-process/tests/fd_probe.c" -o "$FIXTURE/libvitrum_fd_probe.so"
"$BIN/llvm-readelf" -h "$FIXTURE/libvitrum_fd_probe.so" | grep -q AArch64
"$BIN/llvm-readelf" -lW "$FIXTURE/libvitrum_fd_probe.so" | awk '$1 == "LOAD" { seen++; if ($NF != "0x4000" && $NF != "0x10000") bad=1 } END { exit (!seen || bad) }'
echo "Rust ARM64 candidate built; not activated in production"
