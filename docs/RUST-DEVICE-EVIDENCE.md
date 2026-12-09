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
