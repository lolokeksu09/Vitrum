# C/Rust physical-device evidence

This is a read-only measurement tool and test protocol, not a completed device test.
Use the same real ARM64 phone, server, network, routing policy and workload for both backends. Record the APK SHA-256 from the exact published C APK or Rust CI artifact, not an earlier build. Select the ADB serial explicitly (see adb devices -l). Keep the app and server configuration local; the tool outputs aggregate numbers only. It never installs APKs, changes permissions, stops VPN or accesses subscriptions, keys, logs or traffic contents.

Run from the repository root with Python 3 and ADB, for each selected phase:

```sh
python3 tools/rust-device-evidence.py --serial "$SERIAL" --package app.rayclient --sha256 "$C_APK_SHA" --phase connected
python3 tools/rust-device-evidence.py --serial "$SERIAL" --package app.rayclient.clone --sha256 "$RUST_APK_SHA" --phase connected
```

Set the variables from the actual ADB target and artifact checksums. On the same target, capture idle (open application but not connected), connected (same workload), reconnect, failover, probe and after-stop. Collect several snapshots per phase under the same conditions; recent CPU percentages are sampled from Android dumpsys cpuinfo, not a benchmark. PSS/RSS are KiB and FD counts are available only if Android permits them. Missing values are null, never assumed zero. Process counts include only the selected app's observed direct Xray children; they cannot exclude orphan processes. The tool rejects mismatched installed APKs, non-ARM64 kernels, and changed process inventories during measurement.

For each phase, additionally record the actual VPN result, external browser traffic/lockdown observations, network transitions and manual expected/actual outcomes from [ANDROID_RUNTIME_CHECKS.md](ANDROID_RUNTIME_CHECKS.md). Record the real page size; test both 4096 and 16384 byte devices before claiming both. The script does not verify TUN or leak protection. The Rust instrumentation command remains in [RUST-RUNTIME.md](RUST-RUNTIME.md). Do not clear the main app or uninstall it for a test. The published 2.1.7 testing pre-release defaults to Rust; C remains the comparison and explicit rollback source. Do not promote Rust to stable until the applicable acceptance gates are satisfied.

Local parser and guard regressions: `python3 tools/rust-device-evidence.py --self-test`. Device execution is a separate gate.

## V21 identity checks

The snapshot verifies the installed APK path and SHA-256 both before and after the aggregate resource capture, and rejects an observed change. This is a boundary check, not an atomic snapshot. The device-test kit and optimized Clone artifact now include SOURCE_COMMIT and SHA256SUMS. After extracting the selected artifact, run `sha256sum -c SHA256SUMS` from its root and record `cat SOURCE_COMMIT` with the device results. The source is the actual checkout used by CI. Do not equate Clone results with a signed production APK or use a hash of the artifact ZIP in place of its APK hash. Two additional mocked parser tests cover APK identity changes and stable identity; physical acceptance remains pending.

## V80 — signed 2.2.8 native package and process qualification (2026-12-17)

Exact signed APK source: `feaf5370cd25c511731e8b9ef179cd81a770d063`, version 2.2.8 (310), [build 50069749066](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066), APK SHA-256 `79e828bfe6170211c2e153f61e0e174dee8b60c5a886cda84bc5ac245c27d471`.

- Independently inspected the extracted APK: four AArch64 ET_DYN libraries (Xray PIE, Rust runtime, JNI bridge and AndroidX graphics); all PT_LOAD alignments 0x4000 with congruent offsets/addresses. All four ZIP entries are deflated; current Gradle explicitly uses legacy native extraction packaging. No C libspawn.so or device fixture in the release. Static ELF/package acceptance PASS, not execution on a 16 KiB kernel.
- The previous verifier checked ELF only for Rust/JNI/fixture and presence only for Xray. A synthetic APK with 4 KiB-aligned Xray passed the old check (new regression test failed before the fix). Extend the existing verifier to all packaged ARM64 native libraries, reject unexpected ABIs and require 16 KiB ZIP data alignment for stored native entries. Regression fixtures cover misaligned Xray, wrong-machine third-party ELF, extra ABI, unaligned stored entries and aligned stored entries. Local `python3 tools/verify-rust-apk.py --self-test` and `python3 tools/verify-rust-apk.py candidate <exact signed APK>` PASS. No runtime, signing or CI configuration changed. See [Android page-size guidance](https://developer.android.com/guide/practices/page-sizes).
- [Rust native candidate CI 50053115278](https://github.com/lolokeksu09/Vitrum/actions/runs/50053115278) at `b923b07cd320f2cf53562f95d800ecc2db672979`: 15 host tests passed, ARM64 build/JNI/Clone/unsigned Release package checks passed. This does not execute ARM64 instrumentation or TUN on the phone.
- Prior [2.2.7 signed QA](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359513), artifact 17007073594: independently read `native-exec-probe.txt` (shell-only exec exit=139) and `results.txt` (VPN data-plane FAIL; x86_64 native bridge). Direct execution fails outside app JNI, so JNI is not necessary to reproduce that historical failure. Native-bridge/translated Xray incompatibility is a hypothesis; no tombstone or controlled native-vs-translated comparison proving the cause. Do not patch runtime speculatively, downgrade failure, or merge QA #189 on this evidence.
- Maintainer-provided installed APK SHA matches the signed artifact; reported kernel aarch64, API 37, 4096-byte pages and physical functional acceptance. Per-scenario V79 observations and instrumented Rust/Xray/TUN cleanup remain unrecorded; 16384-byte runtime NOT RUN. Preserve pending Rust promotion gate.

### Remaining device execution

Use the existing Rust device-test kit and optimized Clone on a separate ARM64 test installation after verifying its own SHA256SUMS/SOURCE_COMMIT. Execute the existing instrumentation in [RUST-RUNTIME.md](RUST-RUNTIME.md) with `-e expectedPageSize 4096` and on a separate 16 KiB ARM64 environment with `-e expectedPageSize 16384`. Keep main app/data intact; do not overwrite a differently signed Clone. Record six test outcomes and actual page size; the pipe descriptor fixture is not a real TUN. For the official signed main app, capture APK-bound resource snapshots for idle, connected, after-stop, reconnect and failover under controlled conditions; compare observed direct Xray child counts, FD counts where available, and traffic observations from V79. Unknown counts and missing process snapshots are not zero or proof of cleanup. No stable promotion until actual applicable evidence exists.
