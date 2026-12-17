# VITRUM — Android Runtime Regression Matrix

This is a manual verification checklist, **not evidence that tests passed**. Do not mark an item as passed without device evidence.

Target: Android 14, 15, and 16; ARM64; record the verified APK hash and source commit.

| Scenario | Action | Expected result |
|---|---|---|
| Foreground-service rejection | Restrict service launch using device-supported testing tools | No Xray after rejection; visible error and stopped service |
| Background startup | Connect from tile, widget, schedule, and boot where supported | VPN starts or clearly refuses; no crash |
| Network changes | Switch Wi-Fi ↔ mobile while traffic is active | Reconnect; kill switch prevents direct traffic |
| Xray crash | Terminate Xray child in a controlled test | Recover or keep traffic blocked when kill switch is enabled |
| VPN permission revoked | Revoke VPN in system Settings | Cleanup, UI, and notification remain consistent |
| Always-on and lockdown | Enable Android Always-on and block traffic without VPN; restart | System policy is honored; excluded apps are checked separately |
| AutoStore storage failure | Fail storage/Keystore write in instrumentation | Previous list/selected server remains intact; error shown |
| Corrupt JSON cache | Corrupt test-only `autosub.dat` and restart | File is not overwritten; no silent data loss |
| Backup over 8 MB | Select oversized `.vitrumbak` | Rejected with bounded reading |
| Maintainer-signed update | Check available official release | Only maintainer-signed APK is offered |
| Debug update | Check from ephemeral debug-fallback APK | No incompatible in-place update is offered |
| Accessibility | Home, Servers, Routing, Shield, Settings at font scales 1.0/1.3/1.5, TalkBack, dark theme | Controls identifiable and not clipped |
| Short home height | Rotate/use a short window while connected and disconnected | Connect, status, server card, and controls remain reachable by scrolling |
| Scaled UI text | Set font scale 1.3 and 1.5 | Group help, segmented controls, floating tabs, and all controls visible; touch targets >=48 dp |
| Empty server results | Add only a test server, search for nonsense, activate favorites | Clear empty-state explanation and reset; selection/favorites unchanged |
| Routing bypass warning | Enable selected-only/excluded apps and/or an explicit direct rule | UI warns about possible bypass; no unexpected route changes |
| Unknown Shield evidence | Run with and without network self-check | Unknown is labeled; never presented as verified protection |
| Settings search | Search DNS, Protection, and nonexistent words (including the removed Root setting) | Accurate filtering, useful empty state, reset, and Back navigation |
| Diagnostics privacy | Run diagnostics, navigate away, reopen result | Result remains visible and warns before copy |
| Two-app isolation | Install official and Clone on one phone | Both icons available, distinct settings, at most one active VPN |
| Clone replacement | Install new ephemeral-signed Clone over older Clone | Android rejects update if signature differs; back up Clone before uninstall |

Record Android version, device, APK checksum, commit, reproducible steps, expected/actual behavior, and redacted logcat. Never include credentials or subscription URLs.

## Issue #40 — Manual DNS / IPv4 / IPv6 verification on ARM64

This is a **test plan**, not a test result. An HTTP check through the internal Xray service socket in Shield does not prove that a browser or other app uses Android TUN. The VITRUM app itself is excluded from TUN to prevent a VPN loop.

1. Install the test Clone APK. Record Android/firmware, commit SHA, APK SHA-256, date, and network type (Wi-Fi or mobile). Do not record keys, server links, or raw queried domains.
2. Select a profile with "Apps → All" and "Other traffic → Via VPN". **Explicitly verify** that no Direct rules, Russia/LAN bypass, or test-browser exclusions are active; document any required exclusions.
3. Connect VPN. In Privacy Shield, manually tap "Check IPv4 / IPv6". Record states and response times only. A successful IPv4/IPv6 check means an **HTTP response through the Xray service socket**, not absence of leaks. Failure or timeout means UNKNOWN, not "IPv6 blocked".
4. In a **different browser included in Android VPN**, open a public DNS leak test and IPv4/IPv6 connectivity test. Record supported address families and visible network/resolvers without full IP addresses or personal DNS names. Compare resolvers with expected provider and configured DNS/DoH settings. This is manual observation, not an automated VITRUM assertion.
5. Repeat with "Do not use IPv6" enabled and disabled. IPv6 may be unavailable when enabled, but this alone does not prove that traffic cannot bypass TUN. Repeat on Wi-Fi and mobile, including transitions.
6. Repeat with the browser excluded from VPN and with system Always-on/lockdown. Direct traffic from excluded apps is **expected** if Android permits it; do not label it a leak without accounting for the mode. Test lockdown separately.
7. STOP/reconnect/network loss: stale Shield results must disappear. With system blocking enabled, verify in an external browser that direct access is unavailable during stop or tunnel loss.

For every scenario, report PASS/FAIL/UNKNOWN, observed browser route, app/rule settings, and exactly what was tested. A successful Unix-socket response cannot justify "DNS/IPv4/IPv6 leak-free". No automatic telemetry or background requests.

## Manual server switch A → B without disconnecting VPN (PR #56)

Plan for ARM64 Android 16; do not mark PASS until the test is actually performed.

| Scenario | Action | Expected result |
|---|---|---|
| Normal switch | Connect to A, tap B in Servers | TUN remains open; state shows Switching; B becomes selected only after HTTP response through its Xray Unix socket |
| Switch back | Switch from B to A | One active Xray PID; displayed name matches the verified route |
| Unresponsive server | While on A, select a known-unresponsive test B | B is not saved as selected; A is restored; B is never shown as Connected |
| Rollback failure | Simulate preparation/start failure for both A and B | VPN TUN remains open, Xray stopped, `blocked=true`; no leak-free claim without separate test |
| STOP during switch | Tap STOP before DNS/HTTP check of the new target completes | Old watcher does not restart Xray or change selectedId after STOP |
| Rapid taps | Tap B, C, D quickly | At most one switch at a time; selected ID matches the actually verified target |
| Network and IPv6 | Repeat Wi-Fi↔LTE, toggle IPv6, and test an external browser under TUN | Record each address family separately; DNS/IPv6 remain UNKNOWN without observations |
| Lockdown | Enable system blocking without VPN | No external traffic during Xray stop window; verify with a browser included in VPN |

Record APK SHA, Android version, scenario, observation, and PASS/FAIL/UNKNOWN. Do not attach raw server links, keys, or personal DNS names. Emulator CI does not prove real-device routing safety.

## v2.3.0 — automatic recovery (not device-tested)

- Enable automatic switching. When A fails, provide an unresponsive B and working C; C is selected only after a response. Also test a candidate whose Xray process fails to start.
- If all candidates fail but A becomes reachable again, A is restored and a rollback event is recorded; successful-switch count does not increase.
- If A and all candidates are unavailable, TUN remains and traffic is blocked. Repeat with the app kill switch enabled and disabled. Observe external IPv4/IPv6/DNS, not only UI state.
- STOP and STOP→START during candidate preparation, HTTP check, and rollback must prevent old watchers from changing selection or stopping a new Xray process. Manual switching during auto-failover is rejected.
- Repeat with Wi-Fi↔LTE, brief network loss, and Always-on/lockdown. After successful rollback, test a subsequent auto-failover and manual server switch.

## V79 — physical functional acceptance of signed 2.2.8 (310)

Scope: installed main application, package `app.rayclient`, exact source `feaf5370cd25c511731e8b9ef179cd81a770d063`, [signed build 50069749066](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066). Use the official APK, not Clone, for this acceptance. This section supplements the existing scenarios above; it is not a new test runner or claim of physical verification.

### Verified baseline, 2026-12-17

| Evidence | Status | Observation |
|---|---|---|
| Signed APK provenance | PASS | [Artifact 17125570286](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066/artifacts/17125570286); extracted APK SHA-256 `79e828bfe6170211c2e153f61e0e174dee8b60c5a886cda84bc5ac245c27d471` independently recomputed and matches provenance source and release digest. |
| ZIP integrity | PASS | SHA-256 `396f1d71dc4e98ca697aba81c7011e801693be2d8d9cd94b8205e884d55e23bb`, matches GitHub artifact metadata; APK ZIP CRC check passes. |
| Certificate | PASS in signing workflow | Original certificate SHA-256 `8cb8b675f97239948f0b93ac4208464e856397d6141268798129c00337205c61` verified by apksigner in build logs; not independently reverified with apksigner outside CI. |
| Release JVM tests | PASS with 5 skipped | [XML artifact 17124159952](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066/artifacts/17124159952), 190 reports, 1051 cases: 1046 PASS, 5 SKIP, 0 FAIL/ERROR; XML counts independently parsed. |
| Installed APK identity on maintainer phone | PASS (maintainer-provided shell output) | 2026-12-17: installed base APK SHA-256 exactly matches the expected release digest above; kernel `aarch64`, Android SDK 37, page size 4096 bytes. No device-specific filesystem path retained. 16 KiB acceptance remains unverified. |
| Physical functional acceptance | Maintainer confirmed (2026-12-17) | Maintainer explicitly confirmed physical acceptance of the installed signed 2.2.8 candidate. Individual V79 scenario observations were not supplied; retain their NOT RUN status in this evidence matrix rather than infer measured results. This confirmation does not establish 16 KiB compatibility, universal leak resistance or stable promotion. |
| Previous signed 2.2.7 translated emulator data-plane gate | FAIL (historical) | [49810359513](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359513), native execution exit 139; root cause unresolved. Not evidence of a physical 2.2.8 failure or pass. |

### Device identity

Use the existing read-only `tools/rust-device-evidence.py` from the repository with an explicitly selected connected ADB serial. Run from the repository root with Python 3 and ADB:

```sh
adb devices -l
python3 tools/rust-device-evidence.py --serial "$SERIAL" --package app.rayclient --sha256 79e828bfe6170211c2e153f61e0e174dee8b60c5a886cda84bc5ac245c27d471 --phase idle
```

Set SERIAL to the actual selected device; record SDK, kernel architecture and page size. Repeat for connected and after-stop where practical. The snapshot binds the observed installed APK to the expected hash; it does not verify traffic. On a phone using Shizuku/rish, the same read-only identity check can be performed locally:

```sh
rish -c 'p=$(pm path app.rayclient | sed -n "s/^package://p"); test -n "$p" && sha256sum "$p"; uname -m; getprop ro.build.version.sdk; getconf PAGESIZE'
```

A missing digest, ambiguous/split APK path or mismatch is a blocker for exact-APK acceptance, not permission to reinstall, clear data or replace the signing key.

### Required observations

Use two existing maintainer-controlled test servers, an independent browser included in the VPN, a known HTTPS endpoint, and the existing DNS/IP test method above. Preserve the current app configuration and back up before changes. Avoid collecting raw IPs, credentials, subscription URLs, DNS queries or logcat containing personal data. Do not disconnect a production-critical VPN or change Android lockdown without the maintainer's explicit action. Record results for each case separately; if an address family or server is unavailable, report UNKNOWN/NOT RUN rather than PASS.

| ID | Scenario and observable outcome | Result |
|---|---|---|
| V79-01 | Launch, connect on Wi-Fi; included browser actually loads HTTPS and expected exit route is observed. | NOT RUN |
| V79-02 | Repeat on mobile; separate observed IPv4 and IPv6 results, including configured IPv6-disabled mode. | NOT RUN |
| V79-03 | DNS/DoH: compare external included-browser observations to intended resolver/policy; distinguish Shield socket response from TUN evidence. | NOT RUN |
| V79-04 | With continuous included-browser requests, switch Wi-Fi to mobile and back; record recovery and any observed direct access, not merely Connected UI. | NOT RUN |
| V79-05 | Temporarily lose connectivity; recover to working network; stale Shield evidence invalidated and no obsolete session restart after STOP. | NOT RUN |
| V79-06 | Working server A → working B → A; confirm route and selected server after successful validation. | NOT RUN |
| V79-07 | Known unresponsive B while A works; verify rollback and actual included-browser access; test automatic failover only if controlled fixtures exist. | NOT RUN |
| V79-08 | App Kill Switch on during controlled outage/failure; separately test Android Always-on/lockdown with included browser. Record each mode, do not claim universal leak resistance. | NOT RUN |
| V79-09 | STOP and reconnect, including rapid STOP→START; no stale selection, unexpected restart or inconsistent VPN notification. | NOT RUN |
| V79-10 | Excluded browser/direct-rule negative control; verify expected bypass under its configured policy, not classify it as a leak. | NOT RUN |

Record each case as PASS/FAIL/UNKNOWN/NOT RUN with date, exact APK hash, Android SDK/page size, network, relevant policy, expected/observed behavior and redacted evidence. Restore the original network, routing, server and Android VPN settings when finished. Do not infer native 4/16 KiB acceptance, full provider coverage, performance, cross-device backup or TalkBack from these cases. No stable promotion or publication is authorized by V79.
