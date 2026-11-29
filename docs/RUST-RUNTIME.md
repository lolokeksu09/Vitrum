# Native process ownership and Rust JNI candidate

Production: Native.start returns an opaque handle, not an OS PID. All raw JNI calls are private. The registry serializes waitpid/kill and rejects stale handles. The existing libspawn.so, certificate, Xray and TUN behavior remain unchanged. The bounded legacy reaper remains; the new runtime is a separate candidate.

Candidate: native/vitrum-process implements Rust Child ownership, unique handles, pre-exec descriptor inheritance, per-child environment, private log creation, TERM/kill/reaping, and a C JNI argument bridge. No third-party Rust crates. The build pins Rust 1.85.1 and NDK r27c (API 26), validates ARM64 ELF/JNI exports and uploads both libraries and hashes. CI runs four Linux native tests. Device tests are NOT equivalent to Linux tests.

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
This verifies packaged Xray startup/stop without TUN. Before activation, require real ARM64 TUN descriptor inheritance with the signed candidate, start/stop/network change, failover/kill-switch and process cleanup, Android 16+ 16 KiB page compatibility and fallback. The candidate must not replace the published libspawn.so or its checksum before acceptance. No runtime setting or automatic activation exists.

Rust process APIs: https://doc.rust-lang.org/std/process/struct.Child.html and https://doc.rust-lang.org/std/os/unix/process/trait.CommandExt.html.
