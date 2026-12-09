# Native process ownership and Rust JNI candidate

Current checkpoint: signed testing pre-release v2.1.7 uses Rust by default in Release and excludes libspawn.so (run 46428992498). The following earlier sections record historical candidate stages. C remains only in the explicit rollback/debug paths; full physical parity and source retirement are still open.

Production: Native.start returns an opaque handle, not an OS PID. All raw JNI calls are private. The registry serializes waitpid/kill and rejects stale handles. The existing libspawn.so, certificate, Xray and TUN behavior remain unchanged. The bounded legacy reaper remains; the new runtime is a separate candidate.

Candidate: native/vitrum-process implements Rust Child ownership, unique handles, pre-exec descriptor inheritance, per-child environment, private log creation, TERM/kill/reaping, and a C JNI argument bridge. No third-party Rust crates. The build pins Rust 1.85.1 and NDK r27c (API 26), validates ARM64 ELF/JNI exports and uploads both libraries and hashes. CI runs ten Linux native tests and builds an opt-in Clone with instrumentation APK. Device tests are NOT equivalent to Linux tests.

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

## R7 — process ownership follow-up

Candidate polling also reaps exited retired children without waiting for another start/stop. This is opportunistic cleanup, not a dedicated background reaper when nobody polls. Four additional Linux tests cover retired-child collection, simultaneous independent handles, natural exit and removal of both TUN environment names for an isolated process. Added an opt-in ARM64 instrumentation case with two independent packaged Xray processes, no TUN and separate logs. Production C JNI unchanged. The two backends are not yet equivalent in all failure cases: C fork can return a PID before exec failure; Rust spawn reports exec failure synchronously and blocks replacement while a retired child is pending. No performance gain or production readiness is asserted. Physical TUN, failover, kill switch, network transition, cleanup and 16 KiB runtime validation remain mandatory before promotion.

## Post-2.1.6 integration — ordered gates

1. Retired-process ownership: one bounded background reaper per registry, with a 40-poll/50 ms sleep budget (lock contention can extend elapsed time). Preserve ownership and reject replacement on uncertain stop; retry scheduling on later JNI activity. Two host regressions cover background-only cleanup and empty-registry scheduling. CI pending.
2. ARM64 candidate packaging and JNI contract: run the existing Rust workflow, verify library exports/ELF alignment and candidate APK contents; ordinary APKs must remain C-only.
3. Device acceptance: run the opt-in instrumentation on real ARM64, including actual kernel page size; specify `-e expectedPageSize 4096` or `-e expectedPageSize 16384` for the corresponding gate. Instrumentation without TUN does not certify VPN behavior. Record device, kernel page size, APK digest and results.
4. Exercise actual TUN inheritance, reconnect, stop, network transitions, failover, kill switch, DNS/routes and isolated probe cleanup on ARM64. Compare against C on the same device and configuration. Record process/FD counts, CPU/RAM and failures; no performance claim before measurement.
5. Only after gates pass, prepare an author-signed Rust candidate for release qualification, retaining a documented C rollback build path. Verify signer, upgrade/data preservation, 4 KiB/16 KiB runtime and exact-release regressions. Keep backend selection explicit and do not silently fall back in a live VPN session.
6. Promote Rust to default only after candidate acceptance. Remove obsolete C process implementation only in a subsequent independently verified change; keep the small JNI argument bridge until a separate reviewed JNI migration is justified. No change to Xray-core, TV or Lite.

The first patch does not change the production backend, APK signing, TUN/DNS/routing semantics, or public release tags. No physical acceptance is claimed.

## Optimized qualification follow-up

PR #209 merged as `f9bbaba2af50dc1c7de831ff08ead30732a6c7be`; Rust CI 46407692433 passed (12 host tests and ARM64 packaging), alongside PR and Android startup checks. The maintainer reports that the Rust Clone works on their physical device. This is a positive manual smoke result, not a recorded 4/16 KiB, TUN/failover or performance matrix; exact device observations and page size were not supplied.

The next patch adds `-PvitrumRustOptimizedClone=true` together with `-PvitrumRustCandidate=true` to build a non-debuggable, R8-minified and resource-shrunk Clone. The candidate retains the Clone package and test signing, not the author-signed release identity. CI uploads the ordinary instrumented Clone before the optimized build, then checks the optimized APK's package/signature, native libraries, WorkDatabase constructor and non-debuggable flag, and publishes a separate artifact with SHA-256. JNI native entry points are explicitly kept under R8. These checks do not establish runtime behavior on the optimized APK; device qualification and the production signing/backend switch remain open. Do not uninstall or clear the main application to test the Clone; if its test certificate differs from a previously installed Clone, back up the Clone before any replacement.

## Release qualification follow-up — 2026-11-30

- PR #210 merged as `9fce96e8da51de4310cf1893c04840945940626b`; all three PR workflows passed, including optimized Clone verification (46412757588). PR #211 merged as `222ecca8495b110720d71de11227daebd865dbbe`; post-merge CI 46412557641 passed. See [RUST-DEVICE-EVIDENCE.md](RUST-DEVICE-EVIDENCE.md).
- Maintainer reported `OK (3 tests)` for the ARM64 Clone instrumentation, 2.194 seconds, using the test kit from run 46412757588. This is a reported physical result, not a 16 KiB test or live TUN/failover/kill-switch acceptance. The optimized Clone itself has not yet been device-qualified.
- Introduce a separate `-PvitrumRustReleaseQualification=true` path to assemble and inspect the unsigned, non-debuggable main-package Release with Rust JNI. It refuses to configure when the author signing password is present, and cannot be combined with Clone qualification. The existing official workflow explicitly checks absence of Rust libraries before publication. No release version or public tag change in this patch. Exact-head CI pending.
- Signed 2.1.7 with Rust and default activation remain separate gates; retain the C build path until device evidence and release acceptance are recorded. No production switch, no changed routing or signing key.

## Android descriptor acceptance follow-up

PR #212 merged at `73ce44ec5746d5316744e0f26f7edf69eccdcb46`: unsigned Rust main-package Release assembly, R8 and package verification, signing rejection, PR checks and release artifact roundtrip passed. Rust still not enabled in official builds.

Add two physical ARM64 instrumentation cases to the existing three: use an Android pipe with FD_CLOEXEC set, pass its descriptor through the common Native JNI start path into a synthetic child PIE, read a fixed marker after exec, verify both TUN environment names and unchanged parent descriptor flags; reject an invalid descriptor before exec. The fixture is included only in the non-optimized opt-in Rust Clone, never in ordinary builds, optimized Clone or Release. APK checks enforce that isolation. This is a descriptor inheritance test, not actual TUN packet flow or failover acceptance. CI compiles the five tests; run them on hardware with the same documented instrumentation command and explicit page-size argument where available. Prior 3/3 PASS remains valid for the earlier test kit only. No production networking changes.

## 2.1.7 promotion preparation

PR #213 merged at `4c8942af558df5bb60b931f42e528a8548016410` after all three CI workflows passed; five Android tests are compiled, only the previous three have reported physical PASS. The 2.1.7 (292) promotion branch selects Rust by default in Release and removes libspawn.so from Rust APKs; the old C source and explicit `-PvitrumReleaseBackend=c` build remain for rollback, ordinary debug and x86_64 UI-only CI. No runtime fallback. Shared pinned toolchain setup feeds the existing official workflow. The release guard reads `docs/releases/rust-promotion.json` before signing or publication; pending is deliberately rejected. The record is maintainer-attested evidence, not independent runtime verification. Do not change pending to accepted without the real matrix. Signed candidate and exact-APK upgrade/rollback acceptance remain open. No tag or official APK created.

## Maintainer-authorized testing pre-release

The maintainer requests a signed 2.1.7 pre-release before the complete physical matrix. This supersedes the earlier requirement to finish all physical tests before signing for a testing pre-release only. Manual dispatch must explicitly enable `allow_pending_rust_prerelease`; automatic tag builds retain the strict guard. Failed acceptance remains blocked. No pending result is converted to PASS; the full matrix and exact signed APK acceptance remain mandatory before stable promotion. Previous 3/3 instrumentation and positive Clone smoke are maintainer reports, not the complete matrix.

## V21 qualification follow-up

The existing Rust runtime and JNI ABI are unchanged. Add one host regression for repeated failed exec/invalid descriptor and successful start/stop while an independently owned peer remains alive. The opt-in ARM64 test kit adds a six-round synthetic pipe descriptor lifecycle test interleaving invalid descriptors with successful execs and stale-handle stop calls. The test does not send network traffic or establish a real TUN; it cannot prove absence of leaked descriptors or processes outside the observed handles. CI builds the instrumentation kit and records SHA256SUMS plus the exact checked-out SOURCE_COMMIT (which may be a PR merge revision). Validate these before a device run. The signed release, real 4 KiB/16 KiB tests and the physical promotion record remain separate gates.
