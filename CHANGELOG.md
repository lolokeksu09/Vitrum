# Vitrum Changelog

## Vitrum 2.2.10 (312) — integration candidate (not signed or published)

[Scope and acceptance gates](docs/releases/v2.2.10.md). V85–V91: diagnostic wording, protected subscription preview, routing draft no-op, backup validation, transport-specific diagnostics, bounded diagnostic log and help accessibility. Integrated CI and signing pending. Current signed download remains 2.2.9.

## Vitrum 2.2.9 (311) — signed testing candidate (Actions only; not published)

[Candidate scope and gates](docs/releases/v2.2.9.md).

- V79–V83: physical evidence, ARM64 native layout qualification, ADB resource observations, backup startup validation and routing profile accessibility.
- Integrated source baseline `a4a2da1a6000cb72b2c11e01a13204ce31b2ffe0`; PRs #380–385 merged. All 14 final PR workflows PASS. Integrated [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/50123574348) and [Maestro](https://github.com/lolokeksu09/Vitrum/actions/runs/50123574358) PASS. Independently parsed [JUnit ZIP 17147014349](https://github.com/lolokeksu09/Vitrum/actions/runs/50123574348/artifacts/17147014349): SHA-256 `b6398e5ef7c03af724492e47cdf53d269989202994b963b757191d54d1be7086`, CRC PASS, 190 reports, 1049 PASS, 5 SKIP, 0 FAIL/ERROR. This evidence precedes the version increment.
- [Automatic signed artifact-only build](https://github.com/lolokeksu09/Vitrum/actions/runs/50145552369) PASS from exact main `c3ea7934dde7254d2d044261ead93aa0e0b1fbb4` (2026-12-17); preflight, JUnit, native layout, R8 and author certificate verification PASS, publication job SKIPPED. [Vitrum-release-apk ZIP](https://github.com/lolokeksu09/Vitrum/actions/runs/50145552369/artifacts/17159770721): SHA-256 `c3e26e66f843eec7a9ca55ebb55daaa0de859af9f1fbacabae248f0cd6c1208a`; extracted APK SHA-256 `37e7e12d7e6342125f11bb9a617dfca16dda0bd6c4ca7efa5ff0095adb2abea3` (22874592 bytes). Both digests independently recomputed, ZIP CRC and provenance source/digest match PASS. CI apksigner verified original certificate `8cb8b675f97239948f0b93ac4208464e856397d6141268798129c00337205c61`, package app.rayclient, versionCode 311 / versionName 2.2.9. [Release JUnit XML](https://github.com/lolokeksu09/Vitrum/actions/runs/50145552369/artifacts/17160420947): ZIP SHA-256 `8967d34490307450d9cf9c2e1ce214f9479d7b37c3bffb0887313e230a3a9377`, 190 reports, 1049 PASS, 5 SKIP, 0 FAIL/ERROR. No new GitHub Release; published testing 2.2.7 and stable 2.1.1 unchanged.
- Post-build UI screening: 160 screenshots, 12 paired baseline comparisons; existing Privacy Shield protection-score wording defect recorded in [release notes](docs/releases/v2.2.9.md#post-build-uiux-review-2026-12-17).

## Vitrum 2.2.8 (310) — signed testing candidate (Actions only; not published)

[Candidate scope and gates](docs/releases/v2.2.8.md).

- V74 (#374): detached subscription diff, explicit apply, stale and active-route guards.
- V75 (#375): optional local recovery archive, bounded retention, separate process groups, clear and disable.
- V76 (#376): multi-edit route draft, saved/proposed comparison, explicit apply and stale rejection.
- V77 (#377): paired Android 13 performance evidence; no consistent startup/PSS/CPU threshold signal; frame evidence insufficient.
- V78 (#378): distinguish HTTP timing/no response from game UDP latency/loss; instrument archive and route draft persistence.
- V74–V78 integrated at `625a1a0e3457dd74feea0e70a39866a6aef1ad7c`; identical file tree to tested V78 `0908203c90629b75f5692ed0f3abc695caaa0b8c`. JVM 1046 PASS, 5 SKIP, 0 failures/errors; eight Android instrumentation phases PASS; automated visual checks PASS. Physical acceptance remains open.
- [Signed artifact-only build](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066) PASS from `feaf5370cd25c511731e8b9ef179cd81a770d063` (2026-12-17). [Vitrum-release-apk ZIP](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066/artifacts/17125570286) contains the author-signed APK and provenance; author certificate verified. ZIP artifact SHA-256: `396f1d71dc4e98ca697aba81c7011e801693be2d8d9cd94b8205e884d55e23bb` (not the APK SHA-256). APK SHA-256: `79e828bfe6170211c2e153f61e0e174dee8b60c5a886cda84bc5ac245c27d471`; independently recomputed from the extracted APK and matched to `provenance.txt` (exact source above). Release JVM XML artifact [17124159952](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066/artifacts/17124159952) independently parsed: 190 reports, 1046 PASS, 5 SKIP, 0 FAIL/ERROR; archive SHA-256 `d1fa6c942a371883474ca29c636a38317543258255b57314a2d1d29274e4b92c`. Publication job skipped; no v2.2.8 GitHub Release. Physical acceptance remains pending.

## Vitrum 2.2.7 (309) — published VPN stability testing pre-release

[Scope and release gates](docs/releases/v2.2.7.md).

- V70 (#367): compare only valid same-family IP evidence; clarify Kill Switch limits and audit classification.
- V71 (#368): do not attribute failures to a server when the Android network observation is unavailable or uncertain.
- V72 (#369): reduce redundant idle monitor work and reuse unchanged diagnostic projections.
- V73 (#370): integrated handover, restart admission and stale-evidence regression scenarios.
- [Published signed testing pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.7) from `27d282451c78e4218f0555ff91e4354873f3f78e`; [build](https://github.com/lolokeksu09/Vitrum/actions/runs/49797463581) PASS. Official APK SHA-256: `e0b0d557782a38f52e365cb69ba606721eaceaaeed722e7bee0da06893f5bb78`.
- Release JVM: 1024 passed, 5 skipped, zero failures/errors. Android 13 navigation/showcase passed. [Signed APK Android 15 acceptance](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359513): 16 PASS, 1 FAIL (VPN data plane), 2 NOT RUN. Physical acceptance pending; see [functional audit](docs/FUNCTIONAL_AUDIT_2.2.7.md).

## Vitrum 2.2.6 (308) — integrated VPN reliability testing candidate

[Scope and release gates](docs/releases/v2.2.6.md).

- V63–V68: VPN diagnostics, freshness-aware ratings, Smart Gaming quality, traffic-accounting efficiency, subscription resilience and VPN service ownership boundaries.
- Final V68 PR 4/4 checks passed; merged into main as `e1b94d81461765b930cd09f09e6110a346745679`.
- [Signed testing pre-release published](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.6); [release workflow](https://github.com/lolokeksu09/Vitrum/actions/runs/49596345380) passed. Physical acceptance pending.

## Vitrum 2.2.5 (307) — integrated refactoring and QA testing pre-release

[Published testing APK](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.5). Official asset SHA-256: `82b2411596466efed61a182e8c0bb568a4520f3026f76f4a3d51198d9099bd0e`. Physical acceptance pending.

[Scope and release gates](docs/releases/v2.2.5.md).

- V57 (#347): remove server map and retain country filtering.
- V58–V59 (#348–349): separate UI components and root composition from MainActivity.
- V60–V62 (#350–352): isolate session monitors, child restart orchestration and manual/automatic candidate verification; preserve existing VPN policies. Restore original rollback message templates to satisfy unchanged translation checks.
- Maestro (#353, #358): Android 13 offline navigation, settings search, empty result/reset and return to Home; provision disposable emulator and verify foreground focus.
- Signed testing release published; physical acceptance pending.

## Vitrum 2.2.4 (306) — integrated reliability and QA testing pre-release (2026-12-12)

[Scope and release gates](docs/releases/v2.2.4.md). V51–V55 and Visual, Performance and Reliability QA integrated; final predecessor main PR checks passed.

- Own update requests and reject stale results; lazily compose routing rules and reduce server catalog allocations.
- Handle rejected VPN commands and atomically admit network restarts with existing recovery policies.
- Extend offline Unix-stream JVM contracts, encrypted backup, process recovery and visual/performance regression evidence.
- Existing signing identity, package, Xray version and storage schema retained. [Signed testing pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.4) published from `01ec0b9be16874163bbcf37391d84849242c6cb4`. [Final main CI](https://github.com/lolokeksu09/Vitrum/actions/runs/48946453257): 948 passed / 953 total, 5 skipped, zero failures/errors. [Signed build](https://github.com/lolokeksu09/Vitrum/actions/runs/48946516228) PASS. Official APK SHA-256: `476c8751f042829e743ba7563ceb9be482a120fa64ca6974d98bd3dc8327f2ac`. Physical acceptance pending.

## Vitrum 2.2.3 (305) — integrated performance and stability testing pre-release

[Scope and release gates](docs/releases/v2.2.3.md). V41–V49 integrated in main; 21/21 V43–V49 CI workflows and final main PR checks passed before version bump. Published from `f65dd99148caca7556318b79d5f396a7c60e38a8` as a [testing pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.3). Physical acceptance pending.

### V49 QR import stability candidate

- Retain image import ownership in RootViewModel rather than detached Activity threads; cancel obsolete publication when another image, camera or external link supersedes it.
- Serialize blocking image decoding in one IO lane; release the bitmap on every exit and verify decoded dimensions before allocating pixels.
- Keep the existing confirmation dialog; suppress image results after restore or while app lock is active. No network, storage or signing changes.

### V48 startup candidate

- Lazily initialize home dashboard streams on first access, with one authoritative seed instead of two eager repository reads.
- Reuse already ordered history deques during startup restore and compile the history-key regex once; retain stable sorting for unordered legacy rows.
- Keep startup security, asset installation, maintenance, VPN permissions and storage schema unchanged.

### V47 home rendering candidate

- Separate home traffic download/upload histories, current readings and individual totals into independently observed scopes.
- Build sparkline paths, gradient and stroke in a draw cache, invalidated by the corresponding history, color or drawing dimensions, instead of each draw pass.
- Preserve graph coordinates, colors, labels, accessibility sizing, adaptive layout and traffic accounting. Runtime frame/recomposition measurements pending.

### V46 health storage candidate

- Avoid rewriting an unchanged health-history snapshot after a confirmed atomic save in the same process.
- Invalidate acknowledgement on new samples, retention/size eviction, clear and restore; retry failed writes and recreate missing or metadata-changed files.
- Keep pruning, save call cadence, locking, file schema and fsync/atomic replacement for dirty snapshots. No new storage or migration.

### V45 health history memory candidate

- Encode health history directly into a buffered atomic file candidate, without a complete JSON object tree, full JSON string or full UTF-8 byte-array copy during ordinary saves.
- Share the encoder with backup export, preserve hashed keys, sample ordering, method codes and legacy import; reject raw links at the encoder boundary.
- Preserve fsync and atomic replacement, including partial-write failure cleanup. Physical memory measurements pending.

### V44 background work lifetime candidate

- Retire an observed-cancelled periodic subscription/monitor execution; stop walking remaining subscriptions instead of issuing no-op calls.
- Coalesce identical automatic whitelist and ASN maintenance requests until their existing action finishes; recheck current eligibility at entry and release the reservation on failure.
- Preserve WorkManager names, constraints, intervals, manual refreshes, fetch timeouts and VPN behavior. Physical resource savings not measured.

### V43 resource projection candidate

- Reuse the Home catalog selection/alternative projection only while observing the same immutable server snapshot and selected ID.
- Reuse calendar keys across traffic samples and the exact traffic overview until its date or data changes; keep missing observations, month limits and accounting semantics.
- Use one captured calendar date for the Home daily-traffic cache. No changes to VPN monitoring cadence, requests, storage format or signing. Physical resource measurements pending.

### V42 connection timing candidate

- Use monotonic elapsed time for existing connection-watcher intervals; preserve retry limits, probe conditions, history dates and session ownership.
- Coalesce network handovers, defer pending reconnect during known network loss, and retain network events during an established-session restart.
- Share the existing crash retry budget across failed process launches and child deaths; defer optional timed Hysteria restarts during known network loss.

### V41 catalog performance candidate

- Reuse catalog metadata across search/filter and unrelated updates while preserving fresh history, current measurements, selection and cancellation.
- Add deterministic work-count and invalidation regressions.
- Avoid constructing full diagnostics and ranking server candidates when viewing app traffic; independent lifecycle-scoped observation.
- Bound the dialog-local app icon cache by allocation bytes and release it on disposal.
- Avoid eager full diagnostics and server ranking in the root report dialog; observe only the validated report.
- Avoid zero-delta daily-log date work and repeated same-day serialization of unchanged history, preserving accounting and persistence cadence. Device performance measurement pending.

## Vitrum 2.2.2 (304) — settings redesign testing pre-release (published 2026-12-10)

[Scope and release gates](docs/releases/v2.2.2.md)

- Compact presentation for all 12 settings destinations and all three routing tabs.
- Full-window routing app pickers with native Android icons, search and selected-only filtering.
- Expandable technical options, retained primary actions, confirmations and privacy warnings.
- Bilingual help, current summaries, theme preview and large-font showcase coverage.
- No intended VPN, routing, storage, permissions, signing or native-runtime changes.

Exact integrated CI, screenshot review, merge and signed testing release pending.

## Vitrum 2.2.1 — signed testing pre-release (2026-12-10)

[Release scope and gates](docs/releases/v2.2.1.md)

- Compact Home with policy-derived actions, traffic and tools.
- Fullscreen offline Natural Earth atlas and server quality states; country labels are not real VPN exits.
- Smart Gaming results-first HTTP diagnostics, explicit unknown metrics, comparison and target editor.
- Privacy Shield evidence hierarchy and traffic periods with missing/zero distinction.
- Grouped settings, bilingual search and separate backup/data page.
- Retained root navigation, nested back, safe destination restoration and startup deduplication.
- Evidence-driven feature delivery, JUnit XML gate and visual workflow on source changes.
- Visual corrections: failed latency stays error-colored even on selected server; pending/unknown are neutral; atlas uses existing edge-to-edge dialog setup.

Published as [testing pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.1). Release API records official APK SHA-256 `8b74679e1c2215f5baf2892b877dd5aa2595dcdbe2b2614e2a59b81296757768`; physical acceptance pending.

## Vitrum 2.2.0 — signed testing pre-release (2026-12-09)

[Release scope and gates](docs/releases/v2.2.0.md)

- Orbital connection dashboard, adaptive shared design tokens and filled traffic charts.
- Offline schematic country atlas and interactive catalog filters.
- Smart Gaming 2.0: current HTTP measurement series and shared-scale comparison.
- Privacy Shield 2.0: result distribution, category navigation and diagnostic history filters; move large-font totals outside the ring.
- Visual routing configuration and existing route prediction; no routing changes.
- Interactive daily traffic analytics with 7-day, 30-day and month-to-date periods.
- Finite press and selection animations and navigation feedback.

Published as testing pre-release from `41d2019c25f8982830ed90f3e30ec40a84c80a40` in workflow 48407959758. [Official release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.0), APK SHA-256 `ff0882bf8974923164ef27f5c69478f7de27f7136c0a4049b94e96997b933040`. Physical acceptance pending.

## Vitrum 2.1.16 — signed testing pre-release (2026-12-09)

[Candidate notes and release gates](docs/releases/v2.1.16.md)

- Smart Connect discards obsolete measurements and rechecks the measured server after VPN permission; auto-server decisions do not rely on history belonging to a replaced plan.
- Smart Gaming distinguishes incomplete checks from failed HTTP responses, uses one ranking for recommendations and the list, and displays actual measurement counts.
- Compare up to four servers over retained 24-hour or seven-day history, with per-method success rates, median and P90 when enough observations exist.
- Subscription details show queued/running states, recent refresh attempts, fallback usage and typed failure reasons; history is process-local.
- Privacy Shield separates unverified observations from warnings and explains evidence limitations and recommended actions.
- Journal projections reuse unchanged data, idle polling backs off to 2.4 seconds, identical idle graph writes are avoided and monthly totals use the matching date range.
- Refined home dashboard, connection status card, navigation and adaptive traffic layout.
- Backup operations use a retained ViewModel and application-context repository; existing archive encryption, data formats and destructive confirmation remain.
- Rust qualification adds repeated lifecycle tests and exact APK/source identity checks; the runtime and ABI remain unchanged.

V13–V21 individual PRs #278–#286 and combined PR #287 passed CI. Signed pre-release published from `2ba82537a5f0665207b82adb4f04e0a148b6b4bb`; [official release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.16), APK SHA-256 `523f4d0e42578bf4abfb9f79dbc59493392f00ecd6f4d94a8b2a6d5c4952928a`. Physical acceptance remains pending.

## Vitrum 2.1.15 — signed testing pre-release (2026-12-08)

[Candidate notes and release gates](docs/releases/v2.1.15.md)

- First-run setup rejects obsolete diagnostics when the selected server changes and cancels checks when leaving the page.
- VPN failures retire obsolete session workers and clear transient observations while retaining the existing fail-closed TUN policy.
- Subscription updates preserve surviving selected server IDs and guard stale address-change confirmations; usage counters are bounded.
- Server catalog reuses bounded, expiring health summaries and consolidates country and subscription counts.
- Shared headers adapt to compact screens and enlarged text; long messages scroll; catalog actions and states are accessible to screen readers.
- Rust collects confirmed exited child processes on the next spawn. Packaged native ELF checks validate ARM64 identity, segment bounds and 16 KiB alignment. Superseded Rust qualification runs are cancelled.

Integrated by [PR #276](https://github.com/lolokeksu09/Vitrum/pull/276) into main at `e089054025159ed062ac43d0882e6f7f292aad52`. Its tree matches the tested combined head `4d635e95fab2136ffa56c8ddda3307db3f205d8f`. PR checks, Android 13 startup smoke and Rust qualification passed on the combined head; post-merge PR checks passed. Published source `c3fc65edad6141f37a4fe6d27bf682137ca6dc40`; official APK SHA-256 `ba3ef1fbfe0ccc96e499ea53688f9fd6974d6841a296de596ee4b1d2548c69da`. Author certificate verification is reported in the published release notes. Physical ARM64 acceptance and measured performance remain separate gates.

## Vitrum 2.1.14 — signed testing pre-release (2026-12-07)

[Candidate notes and release gates](docs/releases/v2.1.14.md)

V1–V6 are integrated in main through `6bf72e394c0ad56d07c202e2cf4261a1b3ec38b9`. The V6 source tree matches tested PR #268 head `662b68260a6aa120135f5a50a995ef1d4a9fe916`. [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/47892035453) and [Android 13 startup smoke](https://github.com/lolokeksu09/Vitrum/actions/runs/47892035464) passed. Downloaded JVM XML archive 16092655896 SHA-256 `9599b320a6184f24ea450d8b6a11ff738ca3127f9a68eabb8b7ef49e58873b38` verified: 723 tests, 718 passed, five skipped, no failures or errors. Six TrafficPresentationTest cases passed. The release preparation revision requires its own CI and signed build.

The following stage records describe the changes at their original submission time; the integrated baseline checks above supersede the historical pending CI wording.

### V6 Traffic MVVM

- V6 MVVM traffic slice: extract device traffic history observation and limit presentation into TrafficRepository/TrafficViewModel with a dedicated lifecycle-collected StateFlow. Keep shared settings mutation/rollback, observe history separately from limit edits, refresh the calendar date while subscribed, and derive UI thresholds from TrafficLimit rather than duplicated arithmetic. Limit input reflects accepted state; clear/save share a guarded boundary and respect frozen/demo state. Existing app-traffic diagnostic owner, preferences schema, routing and UI strings remain unchanged. Six presentation regressions authored; exact-head CI and device acceptance pending. V5 JVM artifact 16090872908 verified: 717 total, 712 passed, five skipped, no failures/errors; all eleven V5 tests passed.

### V5 Protected Storage

- V5 protected storage and backup: share protected-field schema; prevent key creation during partial saves while any known protected ciphertext exists, including autoPlans. Export from one persisted snapshot, prefer authoritative autoPlans over cached plans, use legacy fallback only for absent preferences, and block export while restore is frozen. Validate startup collection payloads before replacement, reuse scenario decoder, reject numeric truncation/overflow and ensure bounded stream reads progress even when a provider returns zero bytes. Keep existing preferences keys, AES-GCM/PBKDF2 formats, v1/v2 backup compatibility, rollback path and networking unchanged. Eleven regression cases authored; exact-head CI and device restore acceptance pending. V4 #266 merged d69cf62 with identical tested tree; XML artifact 16090882648 digest da1f1aae64c7f91c5fbb0c85d37bfe52ff6995fb34c95a56007fb2bc82c751e3 independently verified: 706 tests, 701 passed, five skipped, no failures/errors; all nine V4 cases passed.

### V4 VPN Engine

- V4 VPN Engine — connection journal lifecycle: preserve partial log lines across polls without rereading them; use a bounded streaming cursor (1 MB per poll, 16 KiB per line) and discard oversized lines through their newline. Capture the active log EOF on clear so already-buffered and unread old records cannot repopulate the UI; reject obsolete reader/clear epochs before publishing or truncating. Retry transient I/O errors on the existing 800 ms cadence and reset the cursor only after successful rotation or observed file shrink/disappearance. Preserve 400-entry memory retention, 2 MB file rotation, existing parser/encoding, endpoints and runtime. Nine regression cases authored, exact-head CI pending; no device/performance claim. Same-length file replacement between polls is not identified by the cursor. V3 #265 merged 6499abd with identical tested tree; XML artifact 16091040031 SHA-256 a7fb9d04cad6b048083bd3d6f47b9cbfa8e2179302b61eed39803d011caa4393 verified: 697 tests, 692 passed, five skipped, no failures/errors.

### V3 VPN Engine

- V3 VPN Engine — traffic monitoring: unsupported UID counters no longer generate false speed/delta spikes; resume from a fresh baseline and accumulate nondecreasing session totals across counter resets. Use monotonic maintenance cadence and one session-owned publication boundary for speed, accounting and limit checks. Month totals and limit text use one coherent snapshot and ISO month keys; avoid arithmetic overflow in the 80% threshold. Serialize traffic saves. Preserve storage schema, sampling interval, endpoints, routing and native runtime. Eight regression cases authored and one existing test corrected. V2 #264 merged f091c5f; identical tested tree and verified artifact 16087844894: 689 total, 684 passed, five skipped, no failures/errors; all five new tests passed. V3 exact-head CI and physical acceptance pending.

### V2 VPN Engine

- V2 VPN Engine: use atomic coalescing for configuration reload requests; reject obsolete switch admission before any state or notification mutation, keep the watcher alive when a queued target disappears, recheck candidate/recovery process liveness at final commit, and unify the existing network and Hysteria restart path. Preserve endpoints, TUN, DNS, thresholds, native backend and stored formats. Five reload regressions authored; exact-head CI and physical acceptance pending. V1 #263 merged c31d03e with identical tested tree; XML 684 tests / 679 passed / 5 skipped / 0 failures/errors (six V1 cases passed).

### V1 VPN Engine

- V1 VPN Engine: source audit found that only advisory publication checked the HEAD observation owner; obsolete results could still modify health and automatic failover. Bind failure streak, ranking sample, failover admission and game samples/notification to the exact session, PID, connection token, server ID/link and socket. Skip obsolete samples and network-outage health entries; reset game buffers on owner change. Preserve threshold, candidate order, endpoints, TUN, DNS, routing, package, data and native backend. Six JVM cases authored; exact-head CI and physical ARM64 acceptance pending. No APK version change.

## Vitrum 2.1.13 — signed testing pre-release (2026-12-03)

[Release notes and official APK checksum](docs/releases/v2.1.13.md)

- Remove privileged settings, background tuning, root port ownership/reference diagnostics and the ICMP elevation fallback. Ordinary Android functionality remains.
- Ignore and retire the legacy privilege preference while preserving user data; verify the main source tree and service page with CI guards.

## Vitrum 2.1.12 — Shield maintenance signed testing pre-release

- Align DNS warnings in overview and checks; keep incomplete analysis unknown.
- Bind existing diagnostic stages and direct-IP consent to the captured connection; stop obsolete work cooperatively.
- Reject stale port-owner and VPN visibility observations and obsolete root comparisons.
- Prevent already-running checks from repopulating cleared history; preserve live results and process-only retention.
- 13 new regression cases across #253–256. [Candidate scope and acceptance](docs/releases/v2.1.12.md); signed release CI 46654207902 passed; physical acceptance pending.

## Vitrum 2.1.11 — signed Privacy Shield testing pre-release

- Compact overview with prioritized recommendations, grouped checks and expandable technical detail.
- Categorized in-memory history and changes since the previous matching check, without raw identifiers; separate direct-IP consent preserved.
- PR #251 integrated after successful checks (677 JVM tests passed, five skipped); [candidate and acceptance](docs/releases/v2.1.11.md). Final candidate CI and signed release 46632696480 passed; physical acceptance pending.

## Vitrum 2.1.10 — signed testing pre-release

- Separate manual proof requests from session invalidation; refresh current Intelligence evidence and discard stale recommendations.
- Cancel VPN speed tests and detailed diagnostics, stop new work and reject partial results; retain existing cleanup and IO limits.
- Reduce server ranking allocations and unused median sorting, preserve history keys and formula; observe DNS inspection only when a result exists.
- Preserve package, signing lineage, Rust/Xray runtime, routing and stored formats. [Candidate scope and acceptance](docs/releases/v2.1.10.md); signed publication verified by release CI 46619513150; physical acceptance pending.

## Vitrum 2.1.9 — signed testing pre-release

- Add local Smart Connect, Smart Failover advisory, Smart Gaming, Adaptive Monitoring, Connection Intelligence and Smart Recommendations.
- Expire gaming recommendations on screen without extra probes; retain historical results. Consolidate Home diagnostics and recommendations into one panel.
- Preserve existing VPN behavior, signer, package and Rust/Xray runtime; no telemetry or new endpoints. Candidate CI and signed publication passed; physical acceptance remains pending. See [2.1.9 release](docs/releases/v2.1.9.md).

## Vitrum 2.1.8 — signed testing pre-release

- Preserve method-specific server measurement history and improve catalog comparison.
- Stage and roll back rejected settings, routing/profile changes and encrypted catalog operations; app picker now requires explicit Apply and supports Cancel.
- Guard quick connection, network scenarios, scheduled execution and diagnostic results against stale state.
- Bound refresh and probe work, close failed connections, cap speed-test body reads and cancel obsolete work cooperatively.
- Reuse catalog history and unchanged rows, isolate home/progress rendering, publish paired traffic samples and use one coherent traffic overview.
- Avoid duplicate startup maintenance after Activity recreation; safely install missing bundled files.
- Deduplicate subscription links before parsing, reduce JSON copy overhead and use staged auto-plan storage.
- Reuse authenticated unchanged ciphertext, reject unreadable protected values, and atomically refresh auxiliary routing caches.
- Rust process backend, Xray version, package and signing identity unchanged. No storage migration or measured resource improvement claimed. Published by release run 46502467977 with the existing author signer. Maintainer reports successful physical-device operation; scenario-specific acceptance remains open. See [scope and verification](docs/releases/v2.1.8.md).

## Vitrum 2.1.7 — signed Rust testing pre-release

- Default ARM64 Release process management uses Rust JNI; exclude legacy C process library from Rust APKs.
- Keep an explicit C rollback build, isolated Clone and Xray-core unchanged.
- Published with the original author signature by run 46428992498; full physical acceptance remains required before stable promotion. No performance gain claimed.

## Vitrum 2.1.6 — signed pre-release

- Consolidate 44 scalar settings updates through one typed change boundary without changing validation or effects; decode nested profile JSON directly.
- Capture routing settings together and preserve unchanged profile identity.
- Separate foreground UI, configuration preparation and traffic sample calculation from the VPN service.
- Share isolated Xray process lifecycle between diagnostics and batch probes; close TLS sockets on failure.
- Stage protected backup restore fields together and attempt rollback on failed/throwing commits.
- Split Settings Compose pages and scope diagnostic subscriptions to the relevant pages.
- Extend opt-in Rust process ownership tests; production backend remains C JNI.
- Integrated CI and official signing passed; published by run 46404913388. Physical-device release acceptance remains pending. See [release scope](docs/releases/v2.1.6.md).

## Vitrum 2.1.5 — signed pre-release

Author-signed APK published; physical acceptance pending. [Scope and acceptance](docs/releases/v2.1.5.md).

- Adaptive Home, catalog, routing, settings and Shield layouts; responsive choices and two-row navigation at large font scale. Android 13 screenshot/navigation checks passed on #199.

- Index geodata labels without reading whole files into RAM; run DNS configuration inspection off the UI thread, with cancellation and progress.

- Separate existing catalog/routing codecs, protect unreadable saved fields from replacement and use one Keystore lookup for a complete encrypted snapshot. Do not schedule settings effects when snapshot preparation is rejected.

- Warn about overlapping literal user rules with different actions, and hide DNS inspection when its settings or connection epoch changes. Configuration analysis only.

- Bind VPN permission callbacks to the original selected server and session; discard stale diagnostic results and preserve rule editor feedback on rejected saves. PR checks and startup passed; physical acceptance pending.

- Filter ordinary and JSON auto servers, compare up to four selected entries, inspect safe auto-plan counts, observe subscription refresh status and GeoIP validation stage with rejected CIDR. No relaxation of GeoIP validation.

- Track probe batches by owner, display progress and cancellation, retain last 20 batch summaries in memory, bound DNS workers and keep unmeasured ping values. HEAD VPN no longer clears unrelated pings.

- Share isolated Xray runtime between latency, game and throughput probes. Include JSON auto plans in game and speed candidates, retain throughput limits and bounded parallelism, report setup failures without treating them as measured loss. Physical acceptance pending.

## Vitrum 2.1.4 — auto-server latency fix (signed pre-release)

- Measure JSON subscription auto-servers through their sanitized Xray balancers rather than silently skipping them.
- Use comparable HTTP HEAD measurements for mixed catalogs when TCP/ICMP is selected; keep HEAD VPN mode unchanged. Limit parallel auto probes to two and clean temporary configurations.
- Regression checks and Android 13 startup passed on PR #190. Physical measurement acceptance is pending. GeoIP rejection remains a separate issue; the validation is unchanged.

## Vitrum 2.1.3 — modernization (signed pre-release)

Prepared changes: release integrity, secure persistence, VPN process lifecycle, MVVM, bounded probes/storage, Graphite/Emerald UI and four primary destinations. Experimental Rust JNI remains Clone-only. See [candidate scope and acceptance gates](docs/releases/v2.1.3.md). [Published author-signed APK](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.3); stable remains 2.1.1.

## Vitrum 2.1.2 — subscription privacy maintenance (signed pre-release)

The fixes merged to `main` after the signed 2.1.1 release are included in the [published, author-signed 2.1.2 pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.2). See [2.1.2 release notes](docs/releases/v2.1.2.md). Promotion to stable requires physical-device acceptance; previous version tags and APKs remain unchanged.

### Fixed
- Subscription error messages no longer show response-body snippets, raw exception messages or user-supplied server-link parse details. Error categories remain actionable, with JVM regression coverage.

### Maintenance
- Remove two completed one-shot pre-release request workflows for 2.1.0 and 2.1.1, leaving the official signed-release workflow intact.
- Synchronize project status, CI workflow inventory and security-reporting documentation.

The public release history is consolidated around the primary releases. Intermediate patches are represented by the consolidated Vitrum 2.0.0 release.

## Vitrum 2.1.1 — WorkManager startup hotfix (stable release)

The signed v2.1.0 pre-release crashed on launch on Android 13 due to a missing `WorkDatabase_Impl` zero-argument constructor after R8 shrinking. Full details: [v2.1.1](docs/releases/v2.1.1.md).

### Fixed
- Preserve the WorkManager/Room generated database constructor used during AndroidX Startup, before MainActivity.
- Add a DEX-level R8 regression check required for both PR and official release CI.
- Add Android 13 startup smoke test coverage for Debug and optimized Release builds.

### Known limitations
- Maintainer confirmed successful installation and launch of the corrected v2.1.1 APK. Complete VPN/TUN and leak-protection behavior across devices is not independently verified.
- The affected v2.1.0 pre-release is superseded by the author-signed v2.1.1 stable release. Keep data intact when updating.

## Vitrum 2.1.0 — toolchain maintenance candidate

This is a maintenance update to the Android build stack, Compose UI dependency set, and asynchronous Kotlin runtime. See [2.1.0 release notes](docs/releases/v2.1.0.md).

### Improved
- Kotlin/Compose compiler 2.4.21 with compatible compilerOptions configuration.
- Coroutines Android 1.11.0; AGP 9.5.1; Gradle 9.6.0; Compose BOM 2026.09.00; Android compile SDK 37.0.
- Material3 Text wrapper for the updated Compose API without changing the application's localization behavior.
- CI dependency checks, JVM unit test coverage, release artifact checks, and test/Clone build compatibility.

### Known limitations
- CI proves building and tested JVM logic, not real-device VPN networking or leak prevention.
- Stable promotion requires physical-device acceptance and verification of the original author signing certificate.

## Vitrum 2.0.0 — consolidated primary release

Full change list: [Vitrum 2.0.0 release notes](docs/releases/v2.0.0.md).

### Added
- Updated onboarding, settings search, server filters, and sorting.
- VPN event history and diagnostic reports.
- Explanations of expected routes for apps, domains, IP addresses, ports, and protocols.
- Manual IPv4/IPv6 checks, DNS port 53 and DoT/DoQ 853 audits, and Android Private DNS visibility.
- Strict DNS address validation and Russian/English localization.
- More convenient routing-profile and server selection from game mode.

### Improved
- Home screen, Material 3 navigation, server lists, and settings.
- Server switching and automatic selection with connection verification and recovery.
- DNS route handling, diagnostics, and privacy-status presentation.
- Atomic auto-server persistence and application update checks.

### Fixed
- STOP/START races, stale results, and false active-server changes.
- Connection recovery and server iteration errors.
- Active-route resets during subscription operations.
- Corrupt GeoData handling, invalid DNS, and Pinger shutdown.
- UI state errors during connection, filtering, and server selection.

### Redesigned
- The home screen and main sections now use a consistent, minimal AMOLED/Material 3 interface.
- Privacy Shield, event history, and route explanations distinguish configuration analysis from observed diagnostic results.
- Subscription, profile, and persistence workflows are more predictable.

## Vitrum 1.0.0 — first primary release
- Initial Android VPN client based on Xray, with server, subscription, and routing support.
- Core connection, server, settings, and diagnostics screens.
- Split tunneling, game exclusions, DNS settings, and backup support.
- GNU GPL v3.0 licensing and third-party component notices.

## Vitrum Lite 1.0.0 — separate ARM32 build
- Separate `app.rayclient.lite` application for Android 6.0+ and ARMv7.
- Connection using a single link or HTTPS subscription, server selection, and encrypted profile persistence.
- Simplified interface for resource-constrained devices.
- Lite installs separately and does not replace the main application.
