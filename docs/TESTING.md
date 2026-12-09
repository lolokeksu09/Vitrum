# Testing and verification

V8 candidate: `VpnSessionGateTest` adds terminal generation retirement, failed-cleanup invalidation, worker-initiated cancellation, and rejection of obsolete retirement. On ARM64, verify initial launch failure with/without effective Kill Switch, failed server switch and restoration, retained TUN in blocked state, explicit STOP/START, and that no stale monitor or notification survives. JVM gates do not establish physical traffic behavior.

This document separates automated checks from claims that require a real Android device. CI results apply only to the commit and environment shown by the corresponding workflow run.

## Pull Request checks

`.github/workflows/pr-check.yml` runs the current focused PR pipeline:

1. focused Clone JVM tests for route explanation and rule validation;
2. full Clone JVM unit tests and JUnit XML reports;
3. retrieval and checksum verification of Xray runtime assets;
4. translation coverage validation;
5. shell syntax validation for the Android 16 Clone UI matrix script;
6. Debug and Clone APK compilation, unsigned release build, and Clone instrumentation compilation;
7. Clone package identity/metadata verification and artifact upload.

This is deliberately a focused pipeline. It is not a complete test suite for every app feature.

## Main release workflow

`.github/workflows/build.yml` runs for eligible version tags or manual dispatch. The main build job runs unit tests, Debug/Clone compilation and Clone instrumentation compilation, then builds the release APK only with the configured author signing key and verifies the expected certificate SHA-256.

The workflow may publish or update a GitHub Release after the build succeeds. A green workflow is not proof of physical-device VPN behaviour. The release must not be promoted to stable until device acceptance has been performed by the maintainer.

## Vitrum Lite

- `.github/workflows/lite.yml` builds the Android ARM32 Xray/JNI runtime, runs Lite JVM tests, assembles the Lite APK, checks its package/minimum SDK/ABI/signature metadata and uploads an Actions artifact.
- `.github/workflows/lite-ui-emulator.yml` runs a UI smoke test using an Android 6 x86 emulator build. This is a UI test only; it is not an ARM32 device test and does not execute the production ARM32 Xray binary on hardware.

## Local build commands

From the repository root on Linux or WSL with the required JDK/Android SDK:

```bash
tools/SETUP_ENV.sh
tools/FETCH_BINARIES.sh --linux
tools/build.sh debug
```

The build helper writes logs under `/tmp/vitrum-build/`. For the configured unit and Clone compilation checks:

```bash
tools/build.sh tests
```

For a Lite ARM32 build, use the pinned Go/NDK requirements documented in [VITRUM_LITE_ARM32.md](VITRUM_LITE_ARM32.md) and run:

```bash
bash tools/build-lite-arm32.sh
./gradlew :lite:testDebugUnitTest :lite:assembleDebug
bash tools/verify-lite-apk.sh lite/build/outputs/apk/debug/lite-debug.apk
```

## Manual and device verification

Use [ANDROID_RUNTIME_CHECKS.md](ANDROID_RUNTIME_CHECKS.md) for the main-app manual runtime matrix and [VITRUM_LITE_ARM32.md](VITRUM_LITE_ARM32.md) for Lite-specific hardware checks.

Record at least the following when reporting device acceptance:
- exact APK filename and SHA-256;
- repository commit or release tag;
- Android version, device model and relevant firmware;
- network type and routing configuration;
- action sequence and observed result;
- PASS, FAIL or UNKNOWN for each scenario.

Do not mark a scenario as passed based only on compilation, emulator UI output, a successful Xray config parse or an HTTP response from an internal diagnostic socket.

## What CI does not prove

CI does not prove:
- absence of DNS, IPv4 or IPv6 leaks on all networks;
- correct routing for every installed application and user exclusion;
- stable operation through every Wi-Fi/mobile transition or device sleep cycle;
- compatibility with every third-party server configuration;
- thermal, memory or battery performance on every supported device;
- physical ARM32 Xray runtime behaviour on the Lite target tablet.

Use UNKNOWN where evidence is unavailable. Do not convert an untested scenario into a PASS.

The full PR JVM suite requires both verified bundled geodata files and compares the bounded file index against the previous byte-array index. Local runs without fetched assets explicitly skip that parity test. Synthetic malformed-envelope, cache replacement and large sparse-file cases do not require downloaded assets.

### V7 onboarding MVVM candidate

`OnboardingMvvmTest` covers repository actions/readiness, duplicate requests, changed-link rejection, clearing a published result on server change, cancellation, and rejected finish. `OnboardingReadinessTest` remains the pure permission/readiness contract. On a device, exercise first launch, adding/selecting a server, back/forward navigation during an explicit check, Activity recreation, notification permission and completion with/without a server. Verify that only an accepted completion with a currently selected server requests the existing VPN permission flow. JVM and emulator smoke are not proof of actual ARM64 VPN operation.

### V9 subscription integrity candidate

Seven added regression cases cover cross-subscription duplicate selection, surviving ID priority, duplicate lease release, case-sensitive URL tokens, proposal ownership, malformed usage and overflow. Device acceptance: refresh overlapping subscriptions, change/decline a proposed address, delete a subscription while refresh is pending, verify old results do not replace the current catalog or dialog, and confirm backup compatibility. No network or physical acceptance claimed.

### V10 catalog performance candidate

Eight new tests cover cache reuse, expiry at the exact daily boundary, mutation, clock reversal, restore, eviction, rating parity, metadata counts and cancellation. Compare catalog filtering with representative large synthetic catalogs and physical-device profiling before claiming a measured speed or allocation improvement.

### V11 adaptive UI candidate

Two new JVM policy tests and expanded translation assertions cover header layout thresholds, enlarged-text detail lines and bilingual status labels. Device acceptance: catalog and settings headers at 320/360/600dp, font scale 1.0/1.3/2.0, light/dark theme, long info/confirm dialogs, offline and busy notices, subscription expand/collapse, sorting, country selection, server actions and TalkBack reading order. JVM policy tests and startup smoke are not visual or accessibility certification.

### V12 Rust runtime qualification candidate

Two host regression tests cover collection of unpolled confirmed exits before successful/failed spawn and independence of live handles. The APK verifier self-test covers malformed/truncated ELF headers, segment alignment and bounds, wrong architecture, duplicate native entries, missing libraries, fixture isolation and C rollback packaging. Require the exact-head Rust qualification, JVM and startup workflows plus physical ARM64 checks before release. No CI timing improvement or physical compatibility is inferred from source inspection.

### V18 performance candidate

Five regression cases cover projection identity/invalidation, event-only updates, bounded journal cadence, unchanged idle speed list and resumed traffic, and date-range totals across year boundaries. Device performance acceptance remains open: compare 2.1.15 and the integrated candidate on the same physical ARM64 device, identical server/profile and OS power mode, with journal disabled/enabled, idle VPN and controlled foreground traffic. Record process CPU time, PSS, journal display delay and battery/energy observations over repeated equal-duration runs; distinguish app from Xray process. Do not compare charging/thermal states or claim energy savings from JVM assertions. Check that the existing VPN watchdog, fail-closed behavior and accounting remain unchanged.
