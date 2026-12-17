# Vitrum 2.2.7 functional audit — 2026-12-16

Scope: main Android app, published author-signed testing APK 2.2.7 (309); Lite/TV excluded. Source `27d282451c78e4218f0555ff91e4354873f3f78e`. SHA-256 `e0b0d557782a38f52e365cb69ba606721eaceaaeed722e7bee0da06893f5bb78` verified by recomputing build artifact and matching signed QA evidence. This is a targeted source and evidence audit, not a line-by-line exhaustive review or complete physical acceptance.

## Verification matrix

| Check | Result | Evidence |
|---|---|---|
| Signed build and publication | PASS | [49797463581](https://github.com/lolokeksu09/Vitrum/actions/runs/49797463581), artifact 17000965097 |
| Release JVM | 1024 PASS / 5 SKIP / 0 FAIL / 0 ERROR | XML artifact 16999376429, 187 suites |
| Android 13 Maestro | PASS | [49755106094](https://github.com/lolokeksu09/Vitrum/actions/runs/49755106094) |
| Android 13 debug showcase | PASS | [49735829352](https://github.com/lolokeksu09/Vitrum/actions/runs/49735829352), artifact 16975302958; synthetic UI, no TUN |
| Signed 2.2.7 Android 15 | FAIL overall | [49810359513](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359513), artifact 17007073594; exact published APK hash and certificate verified |
| QA PR checks | PASS | [49810359592](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359592), QA head ba9b63e99ce7f2aa7dd284b2bfbb0d45d8b9060a |
| Native physical ARM64 and resources | NOT RUN in CI / full device matrix unverified | Maintainer positive feedback only; detailed report not supplied |
| Cross-device backup | NOT RUN | Same-installation restore only |

Signed QA results from results.txt: 16 PASS (signed-install, onboarding, catalog-empty, server-import, server-persistence, routing-sections, profile-create, settings-theme-back, shield-tabs, game-screen, large-font, vpn-permission-cancel, https-subscription, backup-export, backup-restore, crash-buffer); 1 FAIL (vpn-tun-data-plane: Missing enabled UI element: Disconnect); 2 NOT RUN (physical-arm64-and-performance, cross-device-backup). Author certificate verification is an additional successful prerequisite, not a seventeenth scenario. Native-exec-probe.txt: shell-only execution exit=139. Similar failure was observed with signed 2.2.6. Translation incompatibility is a hypothesis; root cause remains unproved. No merge of QA #189 or weakening assertions to obtain a green run.

Visual review: 154 distinct images by content hash from debug showcase archive, including alternate layouts and navigation captures; contact-sheet inspection is not independent interaction testing of every control. Source comparison against tested release candidate showed no changed files. No claim of full TalkBack, live VPN, or all-screen acceptance.

## Existing functionality and remaining gaps

| Area | Existing implementation/evidence | Gap |
|---|---|---|
| VPN | Session/process ownership, recovery, failover, verified switching (RayVpnService, VpnRecoveryTimeline) | Native ARM64/TUN, Wi-Fi/LTE, DNS/IPv6, Kill Switch, provider and long-running resource checks |
| Servers | Import, favorites, filters, ratings, comparisons, Smart Connect (Health, V13/V15/V64) | Physical provider/latency acceptance |
| Subscriptions | HTTPS/JSON refresh, journal, fallback, preservation and active-route guards (Subscriptions, V16/V67) | Manual successful ordinary refresh applies immediately; proposal/diff before commit |
| Network rules | Scenarios, NetworkServerPolicy: Wi-Fi/mobile/roaming/open Wi-Fi/SSID, network server selection and profiles | Real network transitions not certified |
| Routing | RoutingScreen, RouteExplain: saved rules, app inclusion, conflicts, read-only simulation | Multi-edit draft preview before save, not a second routing engine |
| Gaming | V14/V26/V65 HTTP series, median/P90, adjacent variation, failures, comparisons | Not actual game UDP packet loss or latency |
| Privacy Shield | V17/V27/V70 evidence freshness, DNS/IP checks, unknowns, recommendations | External included-app traffic checks; no universal leak-free claim |
| Connection history | VpnEventHistory (40 process-memory events), VpnRecoveryTimeline | Optional bounded persistence between app runs |
| Adaptive monitoring | AdaptiveMonitor skips at most one scheduled stable ordinary-server check in power saver; V66/V72 remove redundant operations | Measured physical CPU/PSS/energy evidence |
| Data | Encrypted backup/export/restore, app lock, protected storage | Separate installation/Keystore restore |
| UI and traffic | RU/EN, dark/light, adaptive layouts, accessibility policies, traffic analytics | Full real interaction/accessibility matrix and comparable profiling |

Do not rebuild Network Rules, Routing Sandbox, Connection Replay, Smart Gaming, Smart Connect, Adaptive Monitor, analytics or Shield as parallel features. Extend verified gaps only.

## Performance evidence

Artifact 16975576837: Android 13 debug synthetic UI, three navigation cycles; comparison INCOMPARABLE_ENVIRONMENT. Median per-run frame P50 87.429 ms, P95 166.940 ms, deadline-miss proxy 92.857%; CPU share 2.299%. Foreground PSS series 105204/105077/107749 KiB, background 98393/98755/98683/98691/98631 KiB; no sustained growth signal within short probe. Background CPU share 0.108%. Frame duration and deadline misses are proxies, not presented FPS or certified jank; instrumentation waits included. No performance regression or battery improvement inferred without a comparable baseline and physical test.

## Next steps

See [post-V73 proposed sequence](ROADMAP.md). V74 subscription diff, V75 optional recovery history, V76 draft route preview, V77 measured performance, V78 remaining acceptance. Each requires approved scope, implementation and independent evidence. Existing automation, privacy, encryption, routing semantics and certificate must be preserved. No production changes, new release or stable promotion in this documentation update.
