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

- Paired capture: PASS, [run 50004976564](https://github.com/lolokeksu09/Vitrum/actions/runs/50004976564); no consistent threshold signal for startup/PSS/CPU; phase-frame evidence insufficient.
- Native ARM64 active VPN: single maintainer-provided resource observation; repeated controlled samples pending.
- Targeted production optimization: blocked on causal evidence; no code change or speed-up claim yet.
- V78 acceptance and final signed APK remain separate stages.

## V81 — physical signed-APK resource baseline (2026-12-17)

Independently downloaded and checked the V77 paired report artifact 17094620496 (ZIP SHA-256 `01cd3f4cebcb8f6d9b99ce04106b0f1852dc1500ffec1580a79704863b154827`, CRC PASS). Median paired candidate-minus-base startup -204.5 ms, start/end PSS +376/+284.5 KiB; all four navigation CPU comparisons NO_CONSISTENT_THRESHOLD_SIGNAL, all phase-frame comparisons INSUFFICIENT_EVIDENCE. No causal production hot path established.

The final V81 patch retains the existing explicit ADB transport and single-snapshot JSON output, and adds bounded 1–10 repeated snapshots (0–120 seconds pause). Each capture verifies the installed APK twice; reject a failed capture or changed SDK/page-size/architecture within a series. Missing PSS/RSS/FD/CPU stays null. No device serial or installed path in the report. The attempted automated Python/rish transport repeatedly failed on the maintainer's physical phone and has been removed from the candidate rather than merged as a working feature. Its root cause is not confirmed. Historical regression results below apply to earlier revisions only.

Local final-script verification: 10 unit tests PASS; explicit ADB transport, sample count/interval, identity and failure paths tested. Real ADB series NOT RUN. For repeated ADB measurements on a trusted host use:

```sh
python3 tools/rust-device-evidence.py --serial "$SERIAL" --package app.rayclient --sha256 "$APK_SHA256" --phase connected --samples 3 --interval 10
```

For Termux on the maintainer's authorized Shizuku phone, the following direct read-only commands produced resource excerpts without the failed Python transport. Verify the SHA-256 against the intended APK and do not send installed paths, credentials or other private data to GitHub. Repeat comparable phases manually; absence of a digest line means the capture is not independently APK-bound.

```sh
rish -c 'p=$(pm path app.rayclient | sed -n "s/^package://p"); sha256sum "$p"; echo "=== PROCESSES ==="; ps -A -o PID,PPID,NAME | grep -E "app.rayclient$|libxray.so$"; echo "=== MEMORY ==="; dumpsys meminfo app.rayclient | grep -E "TOTAL PSS:|TOTAL RSS:"; echo "=== CPU ==="; dumpsys cpuinfo | grep -E "app.rayclient|libxray.so"'
rish -c 'for p in $(pidof libxray.so); do dumpsys meminfo "$p" | grep -E "TOTAL PSS:|TOTAL RSS:"; done'
```

Record date, comparable workload, network and actual VPN observation separately. Recent-window CPU and memory are snapshots, not interval energy/FPS or proof of leak-free traffic; process counts only include observed direct Xray children. Compare phase medians after physical results exist; identify a reproducible hot path with profiling before changing runtime behavior. Startup, battery, long-session growth and real 16 KiB acceptance remain unmeasured. No new APK or stable promotion.

### V81 follow-up — historical rish output framing attempt (superseded)

Maintainer reported `Expected one installed base APK for the selected package`; the previously supplied plain Android base path matches the existing regex. The diagnostic stdout excerpt was incomplete, so the exact real-device transport failure remains unconfirmed. Reproduced the same error with synthetic rish startup/exit noise. Isolate command stdout with explicit shell delimiters, reject incomplete/duplicated frames and unsuccessful commands; distinguish transport failure from invalid/split package paths. Exact APK hash checks and ADB transport unchanged. RED on synthetic noisy output before the fix; 13 local unit tests PASS after it. Local shell-wrapper integration also passes successful output, unsuccessful exit and quoted arguments (3 assertions). Subsequent real-device reruns failed; see below. This transport was removed from the final candidate.

### V81 — first physical resource observation (2026-12-17)

The follow-up Python/rish collectors still failed on the maintainer's device: `Expected one installed base APK for the selected package`, followed by `APK identity response invalid: 0 lines, lengths []` on the shell-side identity variant. Real-device transport remains unqualified; the synthetic tests do not establish its root cause. A direct, read-only rish shell command produced the following maintainer-provided resource excerpt for the connected phase on the previously identified ARM64/API 37/4096-byte device:

| Metric | Observed value |
|---|---:|
| Main application TOTAL PSS | 48313 KiB |
| Main application TOTAL RSS | 177676 KiB |
| Main application TOTAL SWAP PSS | 7043 KiB |
| Main application recent-window CPU | 0.2% |
| One observed Xray process recent-window CPU | 0.5% |
| Xray TOTAL PSS (follow-up command) | 129498 KiB |
| Xray TOTAL RSS (follow-up command) | 132392 KiB |
| Xray TOTAL SWAP (follow-up command) | 0 KiB |
| Approximate combined PSS (sequential observations) | 177811 KiB (173.6 MiB) |

The two displayed CPU values sum to 0.7% in that dumpsys window. One Xray process was shown with parent matching the main application's CPU entry; the process listing excerpt was incomplete. A subsequent `pidof libxray.so` / `dumpsys meminfo` command returned one memory row. Its PID was not recorded, so the sum of main and Xray PSS is an approximate sequential observation, not an atomic measurement. FD counts remain unknown. The digest line was not included in this resource excerpt; the earlier installed APK digest matched signed 2.2.8, but identity was not re-established for this capture. Workload and sample duration are unrecorded. This is a single reported physical observation, not a paired benchmark, full process-cleanup proof, battery result or evidence of improved performance. Obtain repeat comparable samples, after-stop process observations and a controlled workload before diagnosing a hot path. Do not claim V81 complete or change production runtime from this result alone.

## V90 — bounded isolated diagnostic log excerpt (candidate)

Source inspection identified a concrete unbounded allocation: detailed server diagnostics used `log.readLines()` to retain only eight nonblank lines. This is separate from the live VPN watcher. Read at most 64 KiB plus one boundary byte via random access, discard an incomplete leading record before UTF-8 decoding, preserve existing eight-line/220-character/timestamp formatting and indicate when the file excerpt is cropped. An oversized line may be omitted; no claim that the excerpt contains the complete error history. Existing temporary process cleanup, diagnostic cancellation, live VPN and probe policy are unchanged. Standalone Kotlin harness compiled the new helper and passed seven assertions (including 64 MiB sparse file with JVM `-Xmx32m`, empty/small logs, UTF-8, boundary, oversized line and formatting). Exact helper blob must match the locally tested source. Added four repository JVM regression tests. Full Android CI pending; no physical CPU, PSS, battery or speed-up claim. No new signed APK.
