# V77 — performance evidence and next gate

## Observed baseline

Five cold-process launch samples from the Android 13 startup workflow (not cold device boots; x86_64 UI-only builds).

| Revision | Variant | Startup samples (ms) | PSS samples (KiB) |
|---|---|---|---|
| V75 a263914 | Debug | 2404, 2571, 2628, 2894, 2294 | 92631, 92636, 92692, 94007, 92729 |
| V75 a263914 | Release UI | 1951, 1905, 1985, 2153, 2191 | 46525, 46549, 46461, 46513, 46544 |
| V76 7fee24b | Debug | 2200, 2486, 2547, 2292, 2406 | 94162, 94131, 94129, 94135, 94135 |
| V76 7fee24b | Release UI | 1996, 1957, 1843, 1786, 1950 | 47299, 47378, 47284, 47354, 47380 |

Sources: [V75 startup](https://github.com/lolokeksu09/Vitrum/actions/runs/49997164681), [V76 startup](https://github.com/lolokeksu09/Vitrum/actions/runs/49997867048). These separately scheduled runs do not establish an improvement or regression. V75 navigation [run](https://github.com/lolokeksu09/Vitrum/actions/runs/49997164709) reported 15, 17 and 16 valid aggregate frames; CPU measured, but that is not per-screen attribution.

## Paired profiling

The dedicated read-only-permission Actions workflow builds the exact two revisions on one runner with the established temporary x86_64 ABI change. It installs and clears only the CI emulator's synthetic debug package, warms once and measures the second cold process launch. Four pairs, alternating AB/BA/BA/AB, two verified navigation cycles per arm. Raw frame, CPU counters and PSS results retain APK digests, commit/tree and environment metadata. No official APK is signed or distributed. A missing metric is not zero; fewer than 10 valid frames per phase is insufficient. A candidate signal requires all four differences to agree and median paired difference to cross the advisory threshold. This does not isolate a cause by itself; use phase-specific evidence to choose a follow-up trace or focused change.

## Native ARM64 measurement (not run)

Use the existing read-only tool; do not attach a real device to the destructive synthetic emulator workflow. On a PC with ADB and a native ARM64 device with the authorized APK installed, use its actual expected SHA-256:

```bash
adb devices
python3 tools/rust-device-evidence.py --serial "$SERIAL" --package app.rayclient --sha256 "$APK_SHA256" --phase connected
```

Record at least three measurements in comparable operator-controlled phases, including idle, connected, reconnect, failover and after-stop; record the APK digest, device/SDK, workload, network and sampling interval outside this script. The helper does not change settings or generate traffic. Missing counters remain unknown. The phase label is operator-supplied; successful independent Xray/TUN data-plane evidence is still required. Do not infer measured energy or physical FPS from these snapshots.

## Acceptance

- Paired capture: pending CI.
- Native ARM64 active VPN: NOT RUN.
- Targeted production optimization: blocked on causal evidence; no code change or speed-up claim yet.
- V78 acceptance and final signed APK remain separate stages.
