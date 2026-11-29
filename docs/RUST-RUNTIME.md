# Native process ownership and Rust JNI candidate

Production: Native.start returns an opaque handle, not an OS PID. All raw JNI calls are private. The registry serializes waitpid/kill and rejects stale handles. The existing libspawn.so, certificate, Xray and TUN behavior remain unchanged. The bounded legacy reaper remains; the new runtime is a separate candidate.

Candidate: native/vitrum-process implements Rust Child ownership, unique handles, pre-exec descriptor inheritance, per-child environment, private log creation, TERM/kill/reaping, and a C JNI argument bridge. No third-party Rust crates. The build pins Rust 1.85.1 and NDK r27c (API 26), validates ARM64 ELF/JNI exports and uploads both libraries and hashes. CI runs six Linux native tests and builds an opt-in Clone with instrumentation APK. Device tests are NOT equivalent to Linux tests.

## Opt-in Clone
On a Linux host with Rust 1.85.1, the aarch64-linux-android target and Android NDK 27.2.12479018 installed, set ANDROID_NDK_HOME to the actual NDK directory and run:
```sh
bash tools/build-rust-candidate.sh
./gradlew :app:assembleClone :app:assembleCloneAndroidTest -PvitrumRustCandidate=true
```
Install the Clone and its test APK on an ARM64 Android device. Run:
```sh
adb shell am instrument -w -e class app.rayclient.RustNativeCandidateTest -e rustCandidate true app.rayclient.clone.test/androidx.test.runner.AndroidJUnitRunner
```
This verifies packaged Xray startup/stop without TUN. Before activation, require real ARM64 TUN descriptor inheritance with the signed candidate, start/stop/network change, failover/kill-switch and process cleanup, Android 16+ 16 KiB page compatibility and fallback. The candidate must not replace the published libspawn.so or its checksum before acceptance. The opt-in Clone routes every common Native call (VPN, probes, GeoData) through Rust; regular Debug/Clone/Release still use C. Backend selection is fixed at build time with no silent fallback. The experimental Clone must be used only for device testing.

Rust process APIs: https://doc.rust-lang.org/std/process/struct.Child.html and https://doc.rust-lang.org/std/os/unix/process/trait.CommandExt.html.

## Stage 5.5 integration gate

Native Rust retains ownership of a child after an uncertain stop; it attempts TERM for 300 ms, then KILL and bounded reaping for 500 ms. A later spawn is rejected while a retired child has not been reaped. This intentionally prioritizes avoiding overlapping TUN owners over reconnect latency. It does not prove a real TUN handover. Linux tests exercise a TERM-resistant process and pending retirement. APK verification checks that both ARM64 Rust libraries are present in the opt-in Clone, that the Xray executable is packaged, and that normal APKs exclude them. ELF LOAD alignment is checked at cross-build time. CI packages the device test but does not execute Android ARM64 instrumentation. No published release or signing changes.
