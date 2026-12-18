# Vitrum — Current Project Status

Last synchronized: 2026-12-17.  
Primary branch: `main`. Maintenance changes use short-lived PR branches.  
Stable: [2.1.1](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.1). Published testing: [2.2.7](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.2.7). Latest signed candidate: [2.2.9 (311)](releases/v2.2.9.md) (Actions only). Physical upgrade and network acceptance remain open.

## V92 — 2.2.10 (312) integration candidate

V85–V91 combined in a versioned integration branch; exact integrated checks and signing pending. See [scope and gates](releases/v2.2.10.md). Previous standalone notes below remain historical. The verified signed download is still 2.2.9; no publication or stable promotion.

## V84 — 2.2.9 (311) signed testing candidate

Integrated source baseline `a4a2da1a6000cb72b2c11e01a13204ce31b2ffe0`; PRs #380–385 merged. All 14 final PR workflows PASS. Integrated [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/50123574348) and [Maestro](https://github.com/lolokeksu09/Vitrum/actions/runs/50123574358) PASS. Independently parsed [JUnit ZIP 17147014349](https://github.com/lolokeksu09/Vitrum/actions/runs/50123574348/artifacts/17147014349): SHA-256 `b6398e5ef7c03af724492e47cdf53d269989202994b963b757191d54d1be7086`, CRC PASS, 190 reports, 1049 PASS, 5 SKIP, 0 FAIL/ERROR. This evidence precedes the version increment.

[Automatic signed artifact-only build](https://github.com/lolokeksu09/Vitrum/actions/runs/50145552369) PASS from exact main `c3ea7934dde7254d2d044261ead93aa0e0b1fbb4` (2026-12-17); preflight, JUnit, native layout, R8 and author certificate verification PASS, publication job SKIPPED. [Vitrum-release-apk ZIP](https://github.com/lolokeksu09/Vitrum/actions/runs/50145552369/artifacts/17159770721): SHA-256 `c3e26e66f843eec7a9ca55ebb55daaa0de859af9f1fbacabae248f0cd6c1208a`; extracted APK SHA-256 `37e7e12d7e6342125f11bb9a617dfca16dda0bd6c4ca7efa5ff0095adb2abea3` (22874592 bytes). Both digests independently recomputed, ZIP CRC and provenance source/digest match PASS. CI apksigner verified original certificate `8cb8b675f97239948f0b93ac4208464e856397d6141268798129c00337205c61`, package app.rayclient, versionCode 311 / versionName 2.2.9. [Release JUnit XML](https://github.com/lolokeksu09/Vitrum/actions/runs/50145552369/artifacts/17160420947): ZIP SHA-256 `8967d34490307450d9cf9c2e1ce214f9479d7b37c3bffb0887313e230a3a9377`, 190 reports, 1049 PASS, 5 SKIP, 0 FAIL/ERROR. No new GitHub Release; published testing 2.2.7 and stable 2.1.1 unchanged.

V86 follow-up: subscription review Apply availability aligned with protected-route warning; see [roadmap](ROADMAP.md#v86--subscription-preview-acceptance-candidate). Existing repository guard remains authoritative. Exact-head tests pending.

Post-build UI review completed for the available debug showcase: 160 screenshots screened and 12 paired prior-version cases compared. V83 checked-state assertions PASS; one pre-existing misleading Privacy Shield wording defect (medium) recorded. See [candidate evidence and limits](releases/v2.2.9.md). Physical 2.2.9 acceptance remains open.

## V85 — Privacy Shield wording follow-up (candidate)

Correct the confirmed pre-existing settings subtitle and help definition in RU/EN to describe observations and recommendations, not overall protection score. No change to diagnostics, scoring implementation, networking, package or release version. HelpCatalog regression and bilingual emulator assertions added. Initial JVM suite passed; translation gate detected a remaining old string in Onboarding.kt. Updated the onboarding copy to use the same translated definition; exact corrected-head CI pending. Signed 2.2.9 remains unchanged; physical acceptance open.

## 2.2.8 — integrated V74–V78 signed testing candidate

PRs #373–378 merged into main at `625a1a0e3457dd74feea0e70a39866a6aef1ad7c`; zero changed files relative to tested V78 `0908203c90629b75f5692ed0f3abc695caaa0b8c`. All 15 stage CI runs PASS; final [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/50029926050), [Android 13 startup and instrumentation](https://github.com/lolokeksu09/Vitrum/actions/runs/50029925985), [visual QA](https://github.com/lolokeksu09/Vitrum/actions/runs/50029926003) PASS. 1046 JVM passed, 5 skipped, 0 failures/errors; eight separate-process instrumentation phases passed. The previous missing composite HTTP notification translation was corrected in the same V78 PR; baseline translation gate unchanged. Earlier pending/stacked statements below are historical checkpoints.

[Signed artifact-only build](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066) PASS from `feaf5370cd25c511731e8b9ef179cd81a770d063` (2026-12-17). [Vitrum-release-apk ZIP](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066/artifacts/17125570286) contains the author-signed APK and provenance; author certificate verified. ZIP artifact SHA-256: `396f1d71dc4e98ca697aba81c7011e801693be2d8d9cd94b8205e884d55e23bb` (not the APK SHA-256). APK SHA-256: `79e828bfe6170211c2e153f61e0e174dee8b60c5a886cda84bc5ac245c27d471`; independently recomputed from the extracted APK and matched to `provenance.txt` (exact source above). Release JVM XML artifact [17124159952](https://github.com/lolokeksu09/Vitrum/actions/runs/50069749066/artifacts/17124159952) independently parsed: 190 reports, 1046 PASS, 5 SKIP, 0 FAIL/ERROR; archive SHA-256 `d1fa6c942a371883474ca29c636a38317543258255b57314a2d1d29274e4b92c`. Publication job skipped; no v2.2.8 GitHub Release. Physical acceptance remains pending. Maintainer reports installation of 2.2.8; launch, VPN and full acceptance are not confirmed. Existing build workflow adds opt-in artifact_only mode for manual signing without tag/release creation; original publication mode and physical Rust gate retained. No published release change; stable stays 2.1.1 and published testing stays 2.2.7 until a separate authorized publication. Physical ARM64/TUN, provider/network tests, TalkBack and cross-device backup remain NOT RUN; prior signed 2.2.7 translated ARM64 execution exit 139 remains failed. Do not equate x86 UI or repository checks with physical acceptance. See [candidate notes](releases/v2.2.8.md).

## V82 — backup restore startup parity (candidate)

Source audit of `Backup.normalizeRestore` against `AppStatePersistence.subscriptions` found that restore checked only subscription IDs, whereas startup requires id, url and name. An authenticated copy missing url/name could replace preferences, then lock the catalog on next initialization. Validate with the existing startup decoder before encryption or preference mutation; reject blank/duplicate IDs, preserve serialized subscription metadata and v1/v2 envelope and encryption behavior. No migration, runtime VPN changes, key changes, version bump or release. Three JVM regressions cover authenticated malformed subscriptions, valid v1/default metadata and all protected fields resealed through independent software AES keys. Correct three id-only test fixtures to reflect actual startup schema. Extend the existing isolated Clone backup instrumentation with invalid authenticated subscription restore, unchanged preferences and non-frozen state before the positive restore and restart. Skills applied: systematic-debugging, test-driven-development (regressions authored before applying fix; local RED/GREEN execution unavailable), verification-before-completion. Original V82 head `50746f3c5278d952b619bfbc21fa44a460f536a8`: [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/50100971237), [Android 13 startup/instrumentation](https://github.com/lolokeksu09/Vitrum/actions/runs/50100971367), [Maestro](https://github.com/lolokeksu09/Vitrum/actions/runs/50100971252), and [visual QA](https://github.com/lolokeksu09/Vitrum/actions/runs/50100971385) PASS. Merge-base conflict resolved in HANDOFF only; updated-head CI PASS (PR #384). Local Android SDK unavailable. Software keys and same-install Clone do not certify physical cross-device Keystore restoration. Existing signed 2.2.8 unchanged.

## V78 — remaining acceptance (partial candidate)

Corrected Gaming RU/EN descriptions, variation metrics and ongoing VPN notification to explicitly identify HTTP response timing and unanswered HTTP requests, not game UDP latency/packet loss. No measurement, scoring or VPN semantics change. Existing debug showcase now asserts the new live HTTP labels. Five new isolated Clone instrumentation phases reuse the guarded backup emulator harness: default-off archive, opt-in and actual disk commit, separate process restore, clear, disable, backup exclusion, detached routing preview, explicit application, stale rejection and persisted rule after a further process restart. These exercise repositories/storage, not live TUN or full interactive UI. Authored, execution pending exact-head CI.

V77 paired run [50004976564](https://github.com/lolokeksu09/Vitrum/actions/runs/50004976564) PASS: four pairs on one x86_64 emulator; median paired startup difference -204.5 ms, initial/end PSS +376/+284.5 KiB; all four CPU phase comparisons NO_CONSISTENT_THRESHOLD_SIGNAL; per-phase frame metrics INSUFFICIENT_EVIDENCE. No causal production bottleneck or speed-up established. V77 PR checks PASS. V76 verified JVM 1046 PASS / 5 SKIP / 0 FAIL or ERROR, all three CI workflows PASS. Neither paired run nor instrumentation verifies native ARM64 data plane. V81 retains bounded ADB resource snapshot series and records the maintainer's direct-shell observations (approximate combined PSS 173.6 MiB, displayed CPU 0.7% in one recent window). Automated Python/rish mode failed on the phone and was removed; see [V77/V81 performance evidence](V77-PERFORMANCE.md). No performance improvement, battery or leak-free claim.

V78 still open: author-signed physical ARM64 Xray/TUN and provider/network fixtures NOT RUN; earlier 2.2.7 translated x86_64 native execution exit 139 remains failed, no confirmed root cause. Cross-device backup and TalkBack NOT RUN; prior separate-process same-install backup evidence is not cross-device. V74 actual user-flow review/cancel/apply and V75/V76 interactive UI acceptance not certified by generic screenshots or repository tests. No merge, release/version/signing change or APK publication.

## V77 — paired performance profiling (measurement candidate)

V75 head a2639149f6c796fe3828a5d5f0742406d5de8bc3: all three CI gates PASS after packaging heap correction. V76 head 7fee24bc9749360483e724b9559d7b62002c805f: PR checks and startup PASS; visual QA was running at collection.

Observed Android 13 x86_64 cold process startup/PSS from job logs (five samples per variant; UI only, different CI runners; not an apples-to-apples improvement claim):

| Revision / run | Debug median ms / PSS KiB | R8-release median ms / PSS KiB |
|---|---:|---:|
| V75 / 49997164681 | 2571 / 92692 | 1985 / 46525 |
| V76 / 49997867048 | 2406 / 94135 | 1950 / 47354 |

The existing navigation capture has only aggregate frames and different host conditions. No production hot path has been causally identified. New paired-performance.yml builds exact V75 and V76 source worktrees with only the existing temporary x86_64 ABI substitution, then compares them on one isolated emulator in four balanced pairs AB/BA/BA/AB. Each arm resets synthetic app data, warms once, measures a cold launch, and repeats Servers/Routes/Settings/Home twice with verified hierarchy. Existing frame and CPU parsers are reused, PSS and source/APK identities recorded; missing counters or fewer than ten valid frames per phase stay insufficient. Direction consistency across all pairs and a minimum 20% / absolute floor are advisory, not causal proof. Self-test and actual paired capture pending. No production code, policy, dependencies, signing or published APK changed.

Physical ARM64 measurements remain NOT RUN: no connected native ADB device. Existing tools/rust-device-evidence.py supports read-only SHA-bound app and Xray child resource snapshots. Collect at least three consistent observations per phase (idle, connected, reconnect, failover, after-stop) with the same signed APK, native device and workload; operator phase labels and child existence alone do not prove TUN data-plane acceptance. No battery, physical FPS or active-VPN improvement claim. Do not select or edit a production bottleneck until the observed results justify it. See docs/V77-PERFORMANCE.md.

## V76 — multi-edit routing draft candidate

Detached rules/default-action draft captures the exact profile object and full routing configuration. Add/edit/remove/enable/reorder and default action are local until explicit Apply; Cancel does not persist or restart VPN. Compare saved versus proposed with the existing ordered RouteExplain TUN evaluator and one local geodata/whitelist/ASN snapshot; no app-inclusion, DNS or actual network measurement claim, UNKNOWN stays UNKNOWN. Apply rechecks profile identity, rule references and captured configuration after syntax/geodata validation; existing transactional SettingsMutation/trySave rolls back on failure, no new reload path. Existing ordinary rule editor and read-only subscription profile behavior unchanged. New rule count limited to 512 and input to 8192 characters; existing larger lists may be reduced without silent truncation. Six authored JVM regressions; exact-head CI and targeted interactive UI evidence pending. Stacked on V75 including scoped packaging heap mitigation; no merge or signed APK.

## V75 — opt-in persistent recovery history candidate

The existing VPN event journal now offers a local opt-in archive (default off). It records only fixed event/reason categories, timestamps and bounded counts, at most 40 entries total and seven days. Previous process groups remain separate; no cross-process duration or recovery inference. Explicit disable removes the private preference, and clear removes memory and disk history while retaining consent. Writes use one background worker with a replaceable pending snapshot; saving and failures are visible. An abrupt process death before a pending commit can lose its newest changes. Expired data is pruned on actual startup, VPN event or journal refresh; no scheduled service. Malformed or unknown records are discarded and never grant consent. No network calls, permissions, server IDs, credentials, backup or VPN policy changes. Eight authored policy tests; exact-head CI and device UI/persistence evidence pending. Stacked on V74; no new signed APK.

## V74 — subscription review candidate

Single-subscription manual review downloads and validates the ordinary list and metadata with the existing lease and HTTPS parser, then stages one private in-memory proposal for five minutes. The review dialog shows bounded added/removed names, retained/renamed counts, metadata changes and selected-server removal. Cancel/expiry/failure leaves catalog untouched; apply consumes the exact ticket, requires the unchanged catalog snapshot, current subscription epoch, valid lease and active-route guard, then uses the existing transactional commit. Any catalog publication or backup restore invalidates pending review. Raw links stay in the private payload, not the UI projection or journal. Ordinary single-subscription updates now offer review; bulk/automatic/initial refresh and full JSON update retain their established behavior. JSON review covers ordinary entries only and explicitly leaves auto plans unchanged. Six authored JVM regressions; exact-head CI and real UI/physical acceptance pending. No version bump, signing or published APK.

## Previous checkpoint — published 2.2.7 (309)

Signed testing release published from `27d282451c78e4218f0555ff91e4354873f3f78e`; [release workflow](https://github.com/lolokeksu09/Vitrum/actions/runs/49797463581) PASS. APK SHA-256 `e0b0d557782a38f52e365cb69ba606721eaceaaeed722e7bee0da06893f5bb78`. Main `a46f24693e8d3f783a7562c98c088784fbbf4784` includes disabling scheduled Dependabot version PRs (#372); no dependency upgrades. After branch retirement, main and QA #189 remained. The TV feature branch and routine Dependabot branches were retired without merging their unique changes; archives retained by maintainer. Stable remains 2.1.1.

[Functional audit](FUNCTIONAL_AUDIT_2.2.7.md) is the post-V73 capability baseline. [Signed APK acceptance](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359513) on QA head `ba9b63e99ce7f2aa7dd284b2bfbb0d45d8b9060a`: 16 PASS, 1 FAIL, 2 NOT RUN; [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/49810359592) PASS. Do not merge QA #189 with the VPN gate failing. No physical ARM64, energy or stable claim. Proposed next feature work is recorded in ROADMAP; no implementation approved by this documentation update.

## Historical release preparation — 2.2.7 (309)

Stacked candidate on V73 head `181d49d06a73d2f8fa95c3179f11f9a00ceddcfd`. V70 and V71 merged into main at `7d1b519fe7b39abc5331de195ce999e765e7a97a`. V72 repeat PR checks and Android 13 startup passed; visual QA pending at preparation. V73 PR checks and startup passed. Do not merge the release candidate until V72/V73 are integrated, required CI is green and the base is verified. See [2.2.7 scope and release gates](releases/v2.2.7.md). Signed publication and physical acceptance pending. No stable promotion. Codex automated review unavailable because of usage limits; manual source review is not a Codex pass.

## V73 — integrated regression candidate

Integrate existing network registration, restart admission and Shield evidence policies in two deterministic JVM scenarios: loss invalidates prior evidence, restart is deferred until replacement, late old-network loss cannot disrupt the replacement, and a generation change during restart prevents obsolete resource operations and callbacks. No additional runtime behavior or permissions. V70 corrected head a7bdbd72 passed all four workflows; V71 main PR checks and Android 13 startup passed, UI evidence not yet complete at review. V72 initial head 34acc602 passed 1022/1027 JVM tests (187 reports, 5 skipped, zero failures/errors), translation coverage, Debug/Clone and Android 13 startup; unsigned release packaging failed at packageRelease/IncrementalSplitterRunnable without a nested cause. V72 follow-up e7d0a43e adds stacktrace diagnostics only, not a claimed root-cause fix. Keep existing release/package/physical gates; no stable promotion or signed APK rebuild until integrated main and exact candidate evidence are green. Physical DNS/IPv6/Kill Switch, Wi-Fi/LTE and resource acceptance remain open. V73 is stacked on corrected V72 #369.

## V72 — idle VPN monitor efficiency candidate

Avoid constructing a probe owner and scanning the selected server catalog in the watchdog/game monitor when the corresponding automatic failover/game setting is disabled. Preserve existing lock, owner checks, loop cadence, disabled-mode cleanup and state publication. The watchdog still reads the bounded Xray log every second; reuse one watcher-local derived tail/hint for identical raw text, recompute on any content change (including equal-length replacement and empty/error reads), and continue publishing the projection under the original generation gate. The friendly error parser is pure and receives the same last 800 characters and trigger markers; visible tail remains 1500 characters. No metadata-based file caching, changed file retention, new scheduling, VPN, DNS, routing or persistence changes. Three focused JVM tests cover repeated identical error reads, changed/equal-length content and empty recovery, and exact old tail/marker boundaries. Source-level work reduction only; CPU, PSS and battery gains not measured. Physical comparison and exact-head CI pending. Stacked on V71 #368; merge and reverify in order.

## V71 — conservative network observation for automatic recovery candidate

The watchdog previously treated any exception reading Android's active network as network available. A failed HTTP probe could therefore increase the server failure streak, write misleading health history or disable failover because of a local socket error while platform network evidence was unknown. Require a successful advisory INTERNET capability query for the same active network identity; a missing network, changed identity, missing capability or query exception cannot justify attributing a failure to the server. This does not require Android VALIDATED (which could reject a reachable proxy on restricted networks), establish internet reachability, or alter handover callbacks, TUN retention, retry timing, DNS, route rules or process ownership. Existing generation and observation-owner rechecks remain. Two JVM regressions cover unknown/unavailable observations interrupting failure streaks, resumed confirmed-network threshold behavior, and socket-failure handling. Physical Wi-Fi/LTE, temporary outage and recovery checks remain pending. Stacked on corrected V70 #367; merge V70 first and retarget V71 with exact CI.

## V70 — protection evidence correctness candidate

Maintainer reports basic VPN operation on 2.2.6; this is not full ARM64 acceptance. The existing Shield and audit history compared literal IP strings and could incorrectly award positive evidence for mixed address families or equivalent IPv6 representations. V70 uses the existing validated literal parser and byte equality; mixed families, invalid values and missing observations are UNKNOWN. Comparable equal addresses are WARN/SAME, not proof of leakage; different same-family addresses remain limited exit evidence. Legacy diagnostic uses the same equality rule. Kill switch text separates existing-TUN retention from Android lockdown and does not claim measured traffic blocking. No new requests, permissions, telemetry, storage, routes, DNS configuration or TUN semantics. Three focused JVM cases cover UI score/history parity, family mismatch, equivalent literals and same-family differing exits. CI and physical DNS/IPv6/Kill Switch checks remain pending; use the existing ANDROID_RUNTIME_CHECKS matrix. No stable promotion.

## Previous testing release — 2.2.6 (308)

V63–V68 integrated in main at `e1b94d81461765b930cd09f09e6110a346745679`. All four final V68 PR workflows passed. Prior V63–V68 candidate sections below describe historical scope and gates, not outstanding merges. Current release scope: [2.2.6](releases/v2.2.6.md). Version preparation and post-integration CI must be checked separately. Signed 2.2.6 testing publication confirmed by [release workflow](https://github.com/lolokeksu09/Vitrum/actions/runs/49596345380). Existing releases remain unchanged. Full physical acceptance pending. No promotion to stable.

## V68 — VPN service ownership boundaries candidate

Extract default network callback ownership and evidence state into VpnDefaultNetworkMonitor and the generation/identity-scoped VpnNetworkRegistration. Register, retire, claim and proof invalidation share the existing VpnSessionGate lock; an unregistered listener cannot publish even in the same generation, and an obsolete generation cannot register/claim. Registration failure retires any partial listener; default-network query retains its original advisory fallback. Extract private temporary config, log, executable preparation and child launch parameters into VpnRuntimeConfig. DNS/config building remains outside the lock; private config/socket publication is generation-gated and cleanup remains in the original terminal sequence. RayVpnService keeps TUN, PID ownership, lifecycle, switch/failover, watchdog timing, Kill Switch, native process ordering, notification and public state. No changes to routing, DNS semantics, native backend, socket paths, configuration format, scheduler, permissions or storage. Service source: 862 to 778 lines (including terminal newline). Seven focused network owner tests plus existing policy/session/config tests. Exact CI and physical network handover/fail-closed acceptance pending; V68 stacked on V67.

## V67 — subscription refresh resilience candidate

The prior ordinary import silently discarded invalid/unsupported links; an ambiguous partial response could remove existing entries. Empty parsed JSON could remove every stored auto-plan even though the response had no usable balancer. The refresh boundary now counts recognized/rejected/duplicate ordinary records and recognized/rejected balancer configs; preserve existing ordinary/auto snapshots if the incoming set is empty or contains rejected records and omits any prior links. Clean nonempty replacements may remove obsolete entries, subject to the existing active-route gate; additions remain possible with a partially unsupported response if all existing links survive. Do not merge obsolete credentials into new catalogs. Empty JSON reports partial with reason, never writes an empty auto-store; explicit disable/delete remains available under existing guards. HTTP errors are classified before body parsing and retain only a bounded numeric status, not URL, headers or exception text. Journal retains stage counts and preservation decisions under the existing lease, clear/history bounds, and fallback handling; UI displays them in subscription details and preservation on group header. No new schema, network calls, URL migration, retry policy, routing or signing changes. Six focused JVM cases plus offline debug showcase; exact-head CI and real provider acceptance pending. V67 is stacked on V66; merge in order and retarget to main.

## V66 — background work and resource evidence candidate

Reduce unnecessary work in the existing traffic-accounting loop without changing the one-second UID counter, session totals, daily attribution schema, 60-second maintenance/limit checks, final persistence, VPN/watchdog/game probe behavior or permissions. Network classification is read on first positive delta and refreshed at most once per five seconds of active accounting; idle or unsupported samples need no ConnectivityManager enumeration. A long idle gap refreshes classification on the next positive delta. Traffic preference writes compare the actual current serialized value, so unchanged saves skip editor creation while changed data, external replacement, clear, retention and clock rollback still save. This removes redundant operations, not a measured battery or physical memory improvement. Eight focused JVM cases cover one-hour idle/active workloads, boundary/rollback, invalid counters, changed/unchanged preferences, retention and failed writes. The existing Android 13 reliability QA now captures actual app PSS on disconnected foreground, 15-second background and return on the same process/task, with foreground and crash guards; preserve prior lifecycle scenarios. Existing startup PSS comparison is untouched. No real VPN, Xray memory, energy or physical-device result is inferred. V66 is stacked on V65; merge V65 first and retarget V66 to main, with exact revision CI and artifacts required.

## V65 — Smart Gaming series quality candidate

V65 extends the existing 12-attempt HTTP measurement and five-minute recommendation lifetime. Raw samples supply upper median, nearest-rank P90 only at ten or more successful replies, longest consecutive no-reply streak, and variation between adjacent successful observations (never bridge a failure). Score is 0.3 mean + 0.4 median + 0.3 P90 (observed maximum when P90 is unavailable), + 2 × adjacent variation, + 8 × exact percentage of attempted requests without reply, + 35 × longest failed streak, + 0.25 × max-minus-median. Lower is better; this is a relative heuristic, not predicted UDP/game latency. Preserve the older displayed jitter definition for compatibility. Recommendations and history admission require the original complete, consistent raw series; missing and partial attempts are not invented. Existing minimum nine replies, context ownership, cancellation, five-minute expiry, explicit user selection and verified VPN switching are unchanged. Show median, P90 (unknown when insufficient), burst length and eligible score in result, recommendation and comparison; no new network requests, background workers, permissions, persistence or route changes. V65 is stacked on V64; merge V64 first, retarget V65 to main and verify the final head. Exact CI and physical acceptance pending.

## V64 — freshness-aware server rating candidate

Baseline: aggregate ranking treated GAME and UNKNOWN as HTTP evidence, accepted future samples, and used catalog pings without method or timestamp. New shared HTTP-only ranking counts HEAD/QUICK/MONITOR within 24h; observations up to 6h have weight 1, older observations weight 0.25. Four neutral observations stabilize both components; score = 70% response history + 30% bounded latency utility. This is a ranking heuristic, not predicted uptime. Cache expiration covers the 6h/24h boundaries, future arrival and clock reversal. Catalog displays the score and number of recent/total comparable checks, omits unavailable and mutable auto-plan history; raw legacy history remains available. Failover and candidate preselection no longer use untyped pings; preserve favorites, candidate limits and existing verification/rollback. Fresh batch selection checks the existing monotonic five-minute window and endpoint/strategy; Smart Connect's independent admission/score and Smart Gaming remain unchanged. Watchdog results are correctly tagged MONITOR for new samples. No database or backup schema change, no extra probes or background workers. Catalog clock is scoped to existing UI subscription. Nine new policy tests and one catalog integration case; exact CI and physical acceptance pending.

## V63 — connection recovery intelligence candidate

A bounded projection over existing 40 in-memory VPN events distinguishes underlying network observations, initial process launch, typed restart triggers, requested switching and watchdog failover. Durations use elapsedRealtime, never wall-clock subtraction; coalesced observations retain the original monotonic opening. Missing endpoints, superseded operations, stop, cancelled switches and process end do not imply successful recovery. A process launch or network callback is not proof of internet access; only existing successful route probes qualify the corresponding switch. No extra network calls, telemetry, disk writes, permissions or VPN policy changes. Journal screen and copyable report retain the original raw history, counts and clear confirmation. Added nine focused JVM cases; exact-head CI and rendered/physical acceptance pending.

## Current candidate

2.2.5 (307): V57–V62 and extended Maestro integrated in predecessor main `92b4f5b6b1391b368481b364d106832889998a01`. V62 and corrected Maestro exact-head CI passed; combined main and release-preparation checks must be verified separately. Physical acceptance and signed build pending. See [2.2.5 candidate](releases/v2.2.5.md). Preserve existing 2.2.4 tag and assets.

## Current testing release

2.2.4 (306) published 2026-12-12 from immutable tag/source `01ec0b9be16874163bbcf37391d84849242c6cb4`. V51–V55 (#338–343), Visual QA (#328–330), Performance QA (#331–334), Reliability QA (#335–337), version preparation #344 integrated. All four preparation workflows passed; Codex review unavailable due to usage limit, manual diff review completed. [Final main PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/48946453257) PASS (178 XML reports, 953 tests, 948 passed, 5 skipped, 0 failures/errors). [Official signed build and release](https://github.com/lolokeksu09/Vitrum/actions/runs/48946516228) PASS; published asset SHA-256 `476c8751f042829e743ba7563ceb9be482a120fa64ca6974d98bd3dc8327f2ac`, 22,858,848 bytes, agrees with release body. Author certificate verified by workflow. No local APK re-verification or physical acceptance performed here. Stable remains 2.1.1. Do not rebuild or move the 2.2.4 tag; physical acceptance and resource comparison remain pending. See [2.2.4 release notes](releases/v2.2.4.md).

## Historical 2.2.3 preparation

2.2.3 (305) release preparation: V41–V49 are integrated in main at `0bb57141945acd3c8dce8731925ef926c28ecde3`. All seven V43–V49 PRs #320–326 merged; 21/21 exact-head workflows and 7/7 Codex reviews passed. Main tree matches tested V49 tree `43824031476aba265cebb1b73e7ee60cb78aa11a`; final main PR checks [48753255944](https://github.com/lolokeksu09/Vitrum/actions/runs/48753255944) PASS. V49 test report: 903 passed / 908 total, 5 skipped, 0 failures/errors; Android 13 startup and 280 navigation checks passed. Release version bump and signed artifact still require exact candidate checks. Physical Rust/ARM64 acceptance and before/after resource measurement remain pending. Only the existing maintainer-authorized testing pre-release path is appropriate; no stable promotion. See [2.2.3 release candidate](releases/v2.2.3.md).

Historical implementation notes below predate this integration; use the integration evidence above for current status.

V42 crash recovery block: bounded failed-spawn retry within existing three-attempt budget and generation guards; defer optional Hysteria restart during known network loss. Five regression cases authored. Previous V41 and V42 handover revisions passed 3/3 workflows. Combined revision and physical acceptance pending.

V42 handover block: coalesced network-state-owned reconnect requests; defer claim during known loss, retain events during established-session restart, honor disabled reconnect and session retirement. Four regression cases authored; physical handover acceptance pending.

V42 first connection reliability slice: monotonic watcher interval accounting, unchanged thresholds and session ownership. Separate stacked PR on the V41 branch, not merged into #318. Four JVM regression cases authored; physical clock-change/network-transition acceptance pending.

V41 energy block: avoid date resolution for empty traffic samples and reuse unchanged traffic JSON within the same day. Existing sampling, save and limit-check cadence preserved. All five planned source blocks are now present in #318; four additional regression cases authored. Final CI and physical CPU/PSS/startup/energy measurements pending.

V41 startup block: remove root dialog's eager full diagnostic subscription; observe only owned report, preserving generation invalidation and global report delivery. Four focused tests authored. Exact CI and measured startup improvement pending.

V41 memory block: cap routing app icon LRU at 3 MiB of charged allocations (maximum 96 entries); release on dialog disposal and reject late inserts. Preserve icon size and selection. Three deterministic budget tests authored; exact revision CI and physical memory profiling pending.

V41 second optimization: isolate app-traffic presentation from full diagnostics and defer initial full-state computation until required. Same PR #318; first component passed all 3 workflows at 82d33b2. Combined revision and device performance qualification pending.

V41 catalog performance candidate: active-collector metadata reuse with exact source/ping/selection invalidation, unchanged health reads and filtering. Deterministic work-count regression and cancellation tests added. Exact CI and physical performance profiling pending; no battery or latency improvement claimed.

[V2.2.2 / 304](releases/v2.2.2.md): all 13 settings PRs integrated in candidate #317 targeting main; release version prepared, final exact-head qualification pending. #305–#312 passed three workflows each; #316 startup fetch failed with HTTP 503/504 before application launch and was rerun. No gates waived. No publication or merge yet.

Final settings candidates: Appearance and Traffic, with effective theme preview, compact preferences, on-demand limit editor and separate history reset. Stacked on Data #316; combined to recover the previously interrupted Appearance delivery. Actual CI and visual acceptance pending.

Data and backups candidate: compact password-protected backup actions, contents disclosure and explicit reset separation. Existing backup state machine, dialogs and data-wipe confirmation unchanged. Stacked on Service #315. Actual CI and visual acceptance pending.

Service candidate: compact update source, privacy notice, manual/automatic update controls and memory summary, with technical details on demand. Stacked on Diagnostics #314. Actual CI and visual acceptance pending.

Diagnostics candidate: connection checks first, separate speed comparison and journal sections, editable technical settings on demand. Existing consent, cancellation and result behavior preserved. Stacked on Protection #313; actual CI and visual acceptance pending.

Protection candidate: grouped primary protection, checks/log and privacy controls; on-demand stability settings and preserved limitation/consent notices. Stacked on #312. Actual CI and visual acceptance pending.

Routing Apps candidate: icon-backed full-window selection and prediction, optional package names, selected filter and preserved draft/prediction behavior. Shared picker also benefits Gaming. Stacked on #311; exact CI and visual acceptance pending.

Routing Rules candidate: compact saved-setting summary with expandable existing diagram, visible bypass warning, primary rule creation and existing help. Stacked on Automation #310. CI and actual visual review pending.

Automation candidate: compact master switches, schedule summary, expandable scenarios, trusted networks and server assignments with existing edit/permission guards. Stacked on #309. See TESTING.md; actual CI and visual acceptance pending.

Routing Advanced candidate: compact primary settings and independently expandable technical sections with summaries. Existing routing actions and editable-profile guards preserved. Stacked on Connection #308; exact-head CI and visual acceptance pending.

Connection settings candidate: compact background status and on-demand instructions, human-readable exact schedule summaries with existing editors; startup and history controls retained. Stacked on Network #307. See TESTING.md; CI and visual acceptance pending.

Network and DNS candidate: primary DNS/DoH/traffic settings, advanced controls on demand with current summaries; existing settings effects unchanged. Stacked on Help #306; exact-head qualification pending.

Help page candidate: compact categorized glossary, bilingual search, on-demand explanations; all 16 original definitions retained. Stacked on About #305. See TESTING.md. CI and visual acceptance pending.

About page compact redesign: identity, support and source at top; full licenses/credits, service disclosures and signer evidence on demand. No version or network changes. See TESTING.md. CI and real screenshots pending.

[V40 / 2.2.1 / versionCode 303](releases/v2.2.1.md) integrates V33–V39 and engineering PR #296 in one reviewable tree, plus observed visual corrections. Combined CI, visual acceptance and signed testing release pending. See TESTING.md.

V39 head `2a1dc9e8a5289c211f132045a78208a1632ab42d`: PRs #296–#302 have 20 successful latest workflow results. Showcase synthetic merge `f108c9670873a534719a0981239466f873005abf` matches tree `4917ce9043f3cbc456a325bb71a8bead6ff02341`. Verified archive 16388728345 (`9d5b80b794e145b9c395f37049fcbc747ade513e09006cd0702aa7d8d7beed5a`): 158 JUnit XML reports, 830 tests, 825 passed, 5 skipped, 0 failures/errors. Verified showcase 16389984884 (`74e6813716b1b5e564f8c76d7d1509a3906489c02bcef26947967af6e19e2193`): 65 PNGs, 95 navigation PASS assertions, no nonempty crash logs, actual landscape 2280x1080 and portrait 1080x2280. Six contact sheets reviewed. Verified startup archive 16391284898 (`3a8e1c11bd5ada86cce84daca2b5b2c799ceb22221671d5e60a1d5adccbd6761`): debug and emulator release launch/relaunch PASS; not author-signed ARM64 acceptance. V38 packageRelease failed once without inner cause and passed one retry. These are predecessor results, not evidence for the changed integrated V40 tree.

[2.2.0 / versionCode 302](releases/v2.2.0.md) published as signed testing pre-release 2026-12-09 from `41d2019c25f8982830ed90f3e30ec40a84c80a40`. Official APK SHA-256 `ff0882bf8974923164ef27f5c69478f7de27f7136c0a4049b94e96997b933040`. Physical acceptance pending.

V1–V6 are integrated in main through `6bf72e394c0ad56d07c202e2cf4261a1b3ec38b9`. The V6 source tree matches tested PR #268 head `662b68260a6aa120135f5a50a995ef1d4a9fe916`. [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/47892035453) and [Android 13 startup smoke](https://github.com/lolokeksu09/Vitrum/actions/runs/47892035464) passed. Downloaded JVM XML archive 16092655896 SHA-256 `9599b320a6184f24ea450d8b6a11ff738ca3127f9a68eabb8b7ef49e58873b38` verified: 723 tests, 718 passed, five skipped, no failures or errors. Six TrafficPresentationTest cases passed. The release preparation revision requires its own CI and signed build.

V7 onboarding MVVM candidate: first-run catalog/readiness state is exposed through OnboardingRepository/OnboardingViewModel; existing settings and catalog actions are reused. Pre-connect diagnostics use the existing ConnWizard with lifecycle cancellation and exact selected-server ownership. Onboarding completion/first-server selection use existing settings rollback; a rejected completion cannot enqueue a VPN start. Six focused JVM tests authored; exact-head CI and device acceptance pending. No version, signing, storage schema, VPN routing or published APK change.

V1–V6 stage records below are historical submission notes. CI for those stages completed successfully; physical acceptance remains open. Do not treat this as completion of the entire modernization roadmap.

### V8 VPN terminal lifecycle candidate

Terminal Xray errors and unrecoverable server switches invalidate the failed generation before shared runtime cleanup, cancel sibling monitor threads without interrupting the cleanup caller, clear transient observations and remove temporary runtime configuration. Fail-closed cleanup retains the Android TUN. Startup log initialization is inside the existing failure boundary; a stale log is not used if initialization failed. Four session-gate regression cases authored; exact-head CI and physical acceptance pending. Routing, DNS, thresholds, signing and published APKs unchanged.

### V9 subscription and catalog integrity candidate

Preserve a surviving selected server ID even when another subscription imports the identical link. Guard transient move proposals and refresh messages against stale owners; recheck the accepted HTTPS URL, retain case-sensitive path/query tokens, make lease release idempotent and clamp advisory usage arithmetic. Seven new JVM regression cases authored; exact-head CI pending. No schema, encryption, VPN routing, release or backup migration.

### V10 catalog performance candidate

Cache only derived catalog health summaries by the existing hashed history key, with exact daily-window expiration, backward-clock handling and invalidation on writes, eviction, clear and restore. The cache is bounded by the existing history buckets; it persists nothing. Catalog projection computes country and subscription counts in one cancellable pass. Eight focused regression cases authored; exact-head CI and device profiling pending. No measured latency or memory reduction claimed.

### V11 adaptive UI candidate

Shared screen headers place actions below text on compact widths or enlarged fonts. Informational and confirmation messages scroll within their dialogs. Catalog status changes use opt-in polite announcements, dropdown selections expose selected semantics, subscription groups announce expanded/collapsed state and row actions retain 48dp targets. Enlarged text removes detail truncation and selected rows use theme container foreground colors. JVM policy/translation checks authored; exact-head CI and device UI/TalkBack acceptance pending. No new screens, navigation or network behavior.

### V12 Rust runtime and package qualification candidate

Collect confirmed exited children at the next spawn without discarding live or uncertain handles. Preserve the JNI ABI and existing Rust Release / C rollback selection. Verify the packaged Rust ELF64 AArch64 headers, LOAD bounds and 16 KiB segment alignment, reject duplicate native APK entries and exercise the verifier with synthetic fixtures. Cancel superseded Rust qualification runs on the same PR. Two new Rust host regression cases; exact-head CI and ARM64 acceptance pending. No new release or signing.

## V7–V12 integration

All six patches are integrated via PR #276 at `e089054025159ed062ac43d0882e6f7f292aad52` with the same tree as combined head `4d635e95fab2136ffa56c8ddda3307db3f205d8f`. [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/48130962351), [Rust qualification](https://github.com/lolokeksu09/Vitrum/actions/runs/48130962270), [Android 13 startup smoke](https://github.com/lolokeksu09/Vitrum/actions/runs/48130962544) and [post-merge checks](https://github.com/lolokeksu09/Vitrum/actions/runs/48140606290) passed. Stage notes above are historical. The 2.1.15 preparation revision and signed APK require separate verification; no physical acceptance or measured performance improvement is claimed.

## V13 Smart Connect evidence candidate

Smart Connect rejects successful results older than five minutes on the monotonic clock or from a changed probe URL. JSON auto-plan ranking uses only the fresh success, because stored link-based history cannot identify the measured plan. Preserve the measured context through the Android VPN permission callback and validate again before requesting service start. Manual connect, scoring weights, favorite pool, existing probes, routing and persistence remain unchanged. Four new JVM cases plus expanded plan identity checks; exact-head CI and device acceptance pending. This is not a service-level atomic handoff.

## V14 Smart Gaming candidate

The explicit gaming batch counts attempted HTTP HEAD requests only. Failed setup produces no synthetic loss; failed recovery ends the series with actual samples retained. Partial series do not feed GAME history or recommendation. Display order shares the existing recommendation score including the peak-latency penalty, prioritizes eligible complete results, and shows actual responses and completed attempts per row (RU/EN). No new endpoints, probe limits, live VPN sampling, storage migration or routing changes. Five new JVM cases authored; exact-head CI and device acceptance pending. HTTP response loss is not UDP packet loss.

## V15 server comparison candidate

The existing four-server comparison adds 24-hour and seven-day retained-history windows, same-method success counts, median and P90 (at least ten successful samples). It excludes future and malformed observations, labels auto-plan history limitations and drops deleted server IDs from the visible comparison. Extended history is calculated only while the dialog is observed, using existing bounded Health records, with no new probes, storage migration or change to ranking. Four new JVM cases authored; exact-head CI and device UI acceptance pending.

## V16 subscription refresh journal candidate

The existing refresh lease now publishes queued, running and terminal states. A bounded process-only journal retains up to eight terminal attempts per subscription, for up to 128 completed subscription histories; fallback and typed failure categories are retained without URLs, response content or exception messages. Release retires an unfinished lease as cancelled; stale generations cannot publish after invalidation. The existing information dialog resolves the current subscription by ID and exposes history and per-subscription retry through the existing queue. No new network requests, persistent data format or route changes. Five new JVM cases authored; exact-head CI and device acceptance pending.

## V17 Privacy Shield evidence and recommendations candidate

The existing network evidence freshness rule also governs the clock observation. Expired, future or wrong-session clock measurements cannot override system settings. IPv6 and DNS descriptions explicitly separate settings from verified traffic paths; the overview separates critical, warning and unverified counts, prioritizes protection-related recommendations, and allows all warnings to be expanded. Check cards identify the source of evidence. No new probes, permissions, routing changes, score weights, or automatic settings changes. Four new JVM cases authored. Exact-head CI and device UI acceptance pending.

## V18 performance candidate

The active journal reuses grouped/ungrouped rows, totals and event summaries for unchanged immutable snapshots; projection work runs off the main dispatcher. The log reader keeps 800 ms active/error cadence and backs off successful unchanged EOF polls to at most 2400 ms. This can delay display of new journal entries by up to the polling interval; no change to VPN watchdog or probe frequency. A full zero-speed chart with unchanged total no longer writes identical state. Monthly accounting selects only the matching date range. Five focused JVM cases authored. Device CPU, PSS and energy effects are not measured; exact-head CI pending.

## V19 main dashboard design candidate

The main dashboard uses a centered maximum width, emphasized connection card, neutral Shield shortcut, clearer tool grouping, adaptive server labels, and equally weighted session/day traffic metrics. Navigation keeps the same four destinations with stronger selected typography and earlier two-row fallback at enlarged font sizes. No new animations, network behavior, permissions or stored state. Existing style palette and callbacks retained. One new layout policy test and updated navigation cases authored; exact-head CI and screenshots/device review pending.

## V20 backup MVVM candidate

BackupPanel delegates to an Activity-retained BackupViewModel and application-context repository. Activity owns system document launchers, and backup confirmation/restart dialogs are outside tab navigation. One explicit phase admits each picker result and operation; sensitive fields remain private process-local values, not observable or saved UI state. Existing Backup encryption, bounded read, normalization, transaction, explicit destructive confirmation and VPN idle guard remain. In-flight blocking provider I/O is not guaranteed interruptible; no claim of recovery after process death. Five JVM regression cases authored; exact-head CI and device SAF/rotation/restore acceptance pending.

## V21 Rust qualification candidate

The existing Rust runtime and release backend remain unchanged. One Linux regression exercises repeated failed and successful child starts/stops with a live peer. One additional opt-in ARM64 instrumentation case repeats synthetic descriptor inheritance and invalid-descriptor recovery six times. The qualification workflow records exact source and APK hashes and runs the evidence parser self-test; the resource snapshot rechecks installed APK identity at both boundaries. Two new Python tests cover APK changes and stable capture. All eleven physical promotion gates remain pending; no device run, runtime improvement or production acceptance is claimed. Exact-head CI pending.

## V22 integration candidate

V13–V21 are combined from PRs #278–#286. Each individual head passed PR checks and Android 13 startup smoke; V21 additionally passed Rust qualification (48251597035). The combined revision requires its own CI and physical acceptance. No stable promotion or APK publication is authorized by these results.

## V31 integrated visual qualification candidate

V23–V30 are combined in one tree with all seven original PR heads preserved as parents. Individual PRs #288–#294 each passed PR checks and Android 13 startup smoke (14 successful runs). Combined verification is required separately. V31 reuses press motion for the orbital artwork without shrinking its action bounds; caches decorative ring directions; extends isolated debug-emulator capture with four more home states and expanded atlas interaction. Exact-head tests, screenshot inspection, physical ARM64 and resource acceptance remain pending. No new release or main merge.

## V23–V24 premium dashboard candidate

New orbital single-action connection control with semantic state palette, finite transitions, restrained shared surface outlines and adaptive size tokens. Traffic uses filled charts of actual samples and is positioned before long diagnostic details. Existing HomeActionPolicy, HomeStatusPolicy wording, permission, VPN behavior and data formats retained. No continuous decorative animation or additional requests. Two JVM policy tests authored; CI, rendered screenshots and device interaction pending. No new signed release.

## V25 offline server geography candidate

The server catalog exposes a country-label map from the existing flag metadata scan, with approximate bundled country points, adaptive non-overlapping marker cells and cluster choices. Existing successful ping values provide per-country minimum and measured count, not live geolocation or a new network test. Selection uses the existing country filter, including a single country plus unflagged servers; the full list and all-country reset remain accessible. Bundled source attribution and license are available in the app. Four JVM regressions authored; exact-head CI and screenshot/device acceptance pending. No new network calls, permissions, routing or persisted settings.

## V26 Smart Gaming 2.0 candidate

The existing game dialog gains a dedicated HTTP measurement dashboard, recommended-server card, actual-response batch summary and comparison of up to three current rows on a common scale. Raw series are kept only with current in-memory results, bounded to twelve measured attempts; missing/legacy samples are not reconstructed. Failed HTTP responses break the chart; unattempted slots stay blank. Target-change and recommendation expiry guards remain. Four JVM regressions authored; exact-head CI and rendered/device acceptance pending. No new probes, permissions, persistence or VPN routing changes.

## V27 Privacy Shield 2.0 candidate

The existing overview now shows a five-state count distribution, selectable result filters, category shortcuts, and severity-labeled recommendation cards. History can filter by diagnostic kind and compare adjacent same-kind records. The ring is not a security percentage; unknown and informational observations remain separate. Existing score, consent gates, checks, report and clear semantics unchanged. Four JVM tests authored; CI and visual/device acceptance pending.

## V28 visual routing candidate

The existing routing tab gains a saved-settings flow with application/TUN/rule stages, separate enabled action counts, additional exception groups, default-route label and shortcuts to the existing editors and route preview. The preview renders the existing RouteExplanation verdict and reason; excluded applications do not appear in Xray and unknown remains unknown. No traffic observations or routing changes. Four JVM tests authored; CI and visual/device acceptance pending.

## V29 traffic analytics candidate

The existing traffic settings page adds period selection (7 days, 30 days, calendar month through today), stacked daily download/upload bars, selectable day details, and approximate mobile totals. The coherent TrafficLog overview now carries 31 immutable daily records with explicit missing days. Existing monthly limit calculation, counters, storage, app-traffic permission flow and clear confirmation are unchanged. Four JVM tests authored; CI and visual/device acceptance pending.

## V30 shared microinteractions candidate

Finite selection fills for segmented controls and adaptive navigation; visual-only press scale for shared Pill controls and one existing-platform haptic request on a changed navigation destination. Layout, semantic roles, touch areas, callbacks and native ripple are retained. Uses Compose animator duration scale rather than adding a settings poll or a preference. Three JVM policy tests authored; CI and visual/device acceptance pending. ConnectionHero's finite state animation from V23–V24 remains separate until combined integration.

## Public releases

- [2.1.15 signed testing pre-release](releases/v2.1.15.md) — published 2026-12-08; versionCode 300; source `c3fc65edad6141f37a4fe6d27bf682137ca6dc40`; official APK SHA-256 `ba3ef1fbfe0ccc96e499ea53688f9fd6974d6841a296de596ee4b1d2548c69da`. Published notes report author certificate verification; physical acceptance pending.

- [2.1.14 signed testing pre-release](releases/v2.1.14.md) — published 2026-12-07; versionCode 299; source `a6de947a977e194e118bf256abfdf222fb9d7d6c`; published official APK SHA-256 `1c28600690db0ca1a94b12a70b9ccb0250c3b13fdcfa20489f6d0fe53ad71596`. Release notes report author certificate verification; physical acceptance pending.

- [2.1.13 release record](releases/v2.1.13.md) includes the APK digest, signing evidence and device checks.
- Earlier signed testing pre-release: [Vitrum 2.1.9](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.9), versionCode 294, source `cfb7f21ea562b060315319d7641f9bd10c02ec86`, release CI 46586283143 PASS, SHA-256 `b92529b2ac5e8a9f3a0962f6fe76fa6512c42828df43d0d0816710ef71979ffa`. Physical acceptance pending.
- Previous signed testing pre-release: [Vitrum 2.1.8](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.8), versionCode 293, source `8416dc541c8b42351a867694849afc41a449dc1c`, release run [46502467977](https://github.com/lolokeksu09/Vitrum/actions/runs/46502467977) PASS, APK SHA-256 `d0556f6161923f8a4a00a1b53c7346f4f2a03b1a3d9a2abfb304d4954c83f2a5`. Maintainer reports successful physical-device operation on 2026-11-30; detailed scenario evidence pending.
- Previous signed testing pre-release: [Vitrum 2.1.7](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.7), versionCode 292. Stable stays 2.1.1.

- [Vitrum 2.1.5 signed pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.5) — versionCode 290; source `d805e9cd5745534ce173dccecec9549f76477359`; APK SHA-256 `533f2acb0422a578462e3ae84c56625be6955c17747329b0712573ac9f79f71e`; official build 46393234929 PASS and published. Physical acceptance pending. Stable remains 2.1.1.

Existing releases and tags are retained:

- [Vitrum 2.1.4 signed pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.4) — versionCode 289; exact source `c5fdf42a57a5b5eeb179178fcc5a777c5ea076e6`; APK SHA-256 `9e6817269da0f2b540450b708d39dd534f857784388d4773b996b40c2de58659`. Release CI 46362710326 passed; physical auto-server measurement acceptance pending.

- [Vitrum 2.1.3 signed pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.3) — versionCode 288; source `dcacaae9ec29d938c34528d08f56086f3884f560`, APK SHA-256 `6f19506bb806b4aa12640c259a05b422ee379304cabd554bb2ce803ab1be7c6e`. Signed CI passed. Maintainer confirmed Xray startup and HTTP response on physical ARM64; auto-server measurement defect reported. Emulator QA passed backup and HTTPS subscription scenarios, but ARM translation cannot execute the original Xray binary. No stable promotion.

- [Vitrum 2.1.1](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.1) — current primary stable release, Android 8+, ARM64, WorkManager startup fix.
- [Vitrum 2.1.2 signed pre-release](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.2) — published 2026-11-12; privacy maintenance, Android 8+, ARM64. See [notes](releases/v2.1.2.md).
- [Vitrum 2.0.0](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.0.0) — previous primary stable release, Android 8+, ARM64.
- [Vitrum 1.0.0](https://github.com/lolokeksu09/Vitrum/releases/tag/v1.0.0) — first primary release.
- [Vitrum Lite 1.0.0](https://github.com/lolokeksu09/Vitrum/releases/tag/lite-v1.0.0) — separate reduced ARM32 build, Android 6+.

Do not move or delete release tags. Tag `v2.0.0` points to the source commit used for the published release; later `main` changes are repository/documentation maintenance, not APK changes.

Consolidated changelog: [docs/releases/v2.0.0.md](releases/v2.0.0.md). Public history: [CHANGELOG.md](../CHANGELOG.md). Historical notes `v2.2.0–v2.8.3`, the archived v2.1.0 test candidate and older documents are retained as historical archives, not as currently published releases.

## Structure and builds

- Main application: Android, package ID `app.rayclient`, based on Xray-core.
- Separate Lite build: package ID `app.rayclient.lite`, ARMv7/Android 6+.
- The main Gradle project retains an internal Clone build variant for testing. It is not a separate public product or release.
- Build versions and dependencies are defined in Gradle configuration. Published 2.1.7 (versionCode 292) targets the same package and ABI and defaults to Rust process management. Earlier 2.1.6 used C. Explicit C rollback source and opt-in Rust Clone remain; physical acceptance is pending.

### Remaining GitHub Actions

| Workflow | Purpose |
|---|---|
| `.github/workflows/build.yml` | Main Debug/Clone/Release build and maintainer-signature verification |
| `.github/workflows/lite.yml` | Lite ARM32 build; APK uploaded as an Actions artifact |
| `.github/workflows/lite-ui-emulator.yml` | Lite UI smoke test on an Android 6 x86 emulator |
| `.github/workflows/pr-check.yml` | JVM tests, R8 constructor guard, Debug/Clone/release compilation and package checks |
| `.github/workflows/main-app-startup-emulator.yml` | Android 13 debug and optimized-release UI launch/relaunch smoke (x86_64 only) |
| `.github/workflows/release-artifact-smoke.yml` | PR check of cross-job artifact upload/download integrity |
| `.github/workflows/showcase-emulator.yml` | Manual and release-acceptance PR Android 13 screenshot capture and navigation with synthetic data |

The Lite workflow must not automatically create or overwrite the already published `lite-v1.0.0`. Completed one-shot 2.1.0/2.1.1/2.1.2 release-request workflows and older publisher/retry/probe workflows have been removed. Do not restore them without a specific new release requirement.

## Repository infrastructure

- Community rules and processes: `CODE_OF_CONDUCT.md`, `SUPPORT.md`, `GOVERNANCE.md`, `CONTRIBUTING.md`, and `SECURITY.md`.
- Engineering documentation: `docs/ARCHITECTURE.md`, `docs/TESTING.md`, and `docs/RELEASING.md`; index: `docs/README.md`.
- `.github/CODEOWNERS` assigns `@lolokeksu09` as code owner for all paths. This routes review requests; it does not enforce branch protection.
- `.github/dependabot.yml` configures weekly Gradle and GitHub Actions version updates. This does not confirm that Dependabot security alerts are enabled.
- GitHub Discussions are disabled. Repository About has an English description, but Topics are not configured.
- `main` reports `protected=false` and the repository rulesets list is empty as of 2026-11-12. Required checks and release/tag controls need separate GitHub settings; release immutability was not independently verified.

## Open repository tasks

- Active main-app modernization plan: [ROADMAP.md](ROADMAP.md). TV and Lite are outside this plan.
- PR #167 merged as `b4b436a`; head `a363a86` passed [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/46257813306). No standalone check on the merge SHA was found at audit time.
- Modernization PRs #168–#187 are merged. Latest integration revision before release preparation: `69137330fa2fb1fd6351899f5ec69adaabe807da`. All design PRs passed JVM/build checks and Android 13 startup smoke. 2.1.3 was published as an author-signed pre-release. PR #190 was merged as `a3b5c04209380793e28313caedabfe9a285a3bce` after PR checks and startup smoke passed. Main CI 46318764304 passed. 2.1.4 includes auto-server ping fix and is published; physical measurement acceptance pending. GeoIP validation remains unchanged. Branch/tag rulesets and immutable release settings still need administrator verification.

- At audit time, five main-app dependency PRs were open; do not merge them as part of the modernization unless verified separately.
- `main` is not protected (`protected=false`); required status checks and tag protection are not configured. These are GitHub settings, not source-code properties.
- Vitrum 2.1.1 remains the current stable author-signed APK. Vitrum 2.1.2 is published as an author-signed pre-release with `versionCode 287`; CI verified its official certificate, but physical-device VPN/TUN, DNS and IPv4/IPv6 acceptance remains unverified. The published 2.1.1 tag and APK are unchanged.
- Historical plans and intermediate release notes are retained. Their historical status is stated in the documents; deletion is not required.
- Subscription error messages must not include untrusted response body snippets, URLs or raw exception messages. Regression checks live in `SubscriptionErrorTextTest.kt`; this change is part of the 2.1.2 release candidate.

- Post-2.1.4 modernization approved: see ROADMAP. Patch 1 merged #194 as f19b8f1c8fe2da93c05b8e54b22c4f57ab3d0627; 499 tests, 494 passed, 5 skipped, startup PASS. Physical acceptance pending. Patch 2 merged #195 as 1138a7b350a401c063611e3b9fb2dbcd2d38ebbf; 503 tests / 498 passed / 5 skipped, startup PASS. Patch 3 catalog comparison, type filter, safe plan summary, subscription refresh status and GeoIP failure details pending CI. No GeoIP allowlist change.

- Patch 3 merged #196 as 2ed3c3bb43c32bc51d42094be35f9aee08d3791a; PR checks 46373987434 and Android startup 46373987459 passed on head 77a2bca. GeoIP candidate rejection root cause remains open. Patch 4 PR #197 initial head adee25ca passed PR checks 46375347307 and startup 46375347341. Extended with advisory rule overlap and DNS snapshot ownership; new revision verification pending. Physical recovery, observed DNS/routes and GeoIP candidate remain open.

- Patch 4 merged #197 as 7ea289b671fa65b84175f9c519d4553dc6180355; final head bab69d3 passed PR checks 46377866889 and startup 46377866984. Patch 5 separates persistence codecs, protects unreadable structured fields and gates settings effects on accepted persistence; checks pending. No schema or native backend migration.

- Patch 5 extended in PR #198: read geodata tag indexes without loading whole files, limit cache growth, move DNS configuration inspection to IO with request cancellation. New revision checks pending. GeoSanity and routing semantics on valid data unchanged; actual asset/ARM64 verification remains separate.

- Patch 5 merged #198 as `ad11973d5ddbd4afef65c6e422b8f35b3ff12838`; final head `9dd48cd` passed runs 46380260884 and 46380260925. Patch 6 merged #199 as `457a6cd8d6e112a752139c0f2b796783c31990c7`; final head `ab3b47e96b1cd623b5f486a16639466118528253` passed PR checks 46384347376, startup 46384347279 and screenshot capture 46384347265. Main CI 46387197867 passed. Seventeen synthetic Android 13 screenshots and navigation checks, not signed ARM64 VPN QA. 2.1.5 (290) prepared for official pre-release; source SHA, signer and APK digest will be recorded from actual publication. Stable 2.1.1 remains unchanged.

- Post-2.1.5 refactoring approved; see ROADMAP R1–R8. R1 consolidates 44 simple settings edits and eliminates nested profile JSON reserialization. Exact-head tests pending; no storage or routing semantics change.

## Verification limits

This handoff describes the GitHub repository and its configuration. It does not prove physical VPN operation, DNS/IPv4/IPv6 leak resistance, network transitions, Xray runtime behavior on a specific device, or server availability. Such claims require the corresponding runtime tests.

## Refactoring 2.1.6 candidate checkpoint

R1 #201 and R2 #202 merged. R3–R7 #203–#207 included in combined release preparation, with their exact source commits retained. Combined PR #208 merged at `91b3791e6e30f977445e0496b4c7dc105dc0d831`; main CI 46402233817 passed on retry. VersionCode 291; official APK remains C JNI, ARM64, package app.rayclient. [2.1.6](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.6) signed pre-release published by run 46404913388; APK SHA-256 `1c80f8b5cd9d56b324bc3b268dc54a511009618366eca5ae3386c635714ea61a`. Stable remains 2.1.1. See ROADMAP and release notes for open acceptance; no physical device verification or performance improvement claimed.

## Rust integration follow-up

See the ordered gates in [RUST-RUNTIME.md](RUST-RUNTIME.md). First follow-up branch adds bounded retired-child reaping and actual ARM64/kernel page-size instrumentation guards. CI and physical acceptance pending; production remains C JNI.

- Rust integration 1 merged #209 (`f9bbaba`); 12 Rust host tests and ARM64 packaging PASS (46407692433). Maintainer reports the Clone works on physical hardware, without detailed matrix or page-size evidence. Next: isolated optimized Rust Clone with R8 and packaging guards; official Release remains C. See RUST-RUNTIME.md. New exact-head CI pending.

- Rust follow-up: #211 merged (`222ecca8`) with paired device measurement tooling; #210 merged (`9fce96e8`) with R8-optimized Clone; Rust CI 46412757588 passed. Maintainer reports ARM64 instrumentation 3/3 PASS in 2.194 s. Optimized Clone runtime, 16 KiB hardware, live TUN/failover, and resource comparison are still unverified. Next patch adds an unsigned-only main-package Rust Release qualification and keeps the signed official workflow C-only. No new release published.

- #212 merged (`73ce44ec`), all four PR checks green including unsigned Rust Release assembly and signing rejection. Follow-up adds Android pipe inheritance and invalid-descriptor instrumentation tests with a test-only executable, excluded from Release and optimized Clone. Hardware execution and live VPN matrix remain open; official backend unchanged.

- #213 merged (`4c8942af`) after all CI passed. 2.1.7 promotion patch selects Rust in Release and excludes C from Rust APKs, retains explicit C rollback and adds a fail-closed physical acceptance record before official signing/publication. Only 3/5 instrumented tests have reported hardware results; no live VPN or 16 KiB acceptance. Do not promote until recorded evidence is complete.

- #214 merged (`7097329d41033033a4bc2ee7bef18ca9c57e7b6e`); all four PR checks and main CI 46424282333 passed. Maintainer reports positive optimized Clone smoke. The maintainer authorizes a signed 2.1.7 testing pre-release with incomplete physical acceptance; explicit manual dispatch only. The strict acceptance record remains pending. Stable remains unchanged; no release claimed until actual workflow succeeds.

- #215 merged as `178746a4efe0e47e13f6705f1148f85e535e2519`. Main CI 46428155865 passed; release run 46428992498 succeeded. [2.1.7](https://github.com/lolokeksu09/Vitrum/releases/tag/v2.1.7) published as signed testing pre-release, APK SHA-256 `e24616299f6c6bf58c2e52d62645c31043788e3c7622d1194e5fbbc470fee886`, 22672136 bytes; original signer verified by CI. Stable unchanged; full physical matrix pending. Active closure audit and remaining implementation work are in ROADMAP.md.

- #216 merged `f0e8e3be48064abe487561e0d4d01eac95ab5a00` after PR checks and Android startup passed. Added method-aware history/comparison and stale auto-plan best-selection guard. Next settings rollback slice in ROADMAP; no new APK yet.

- #217 merged `588cdb6c9b7d7155e86df42033b645ed3915dc09`; both exact-head checks passed. #218 standalone checks passed; integrated with main and ordinary catalog follow-up; new checks pending. Existing 2.1.7 APK unchanged.

- #218 and #219 merged after both exact-head checks each passed; merge trees match tested heads. Catalog transactions and ordered catalog UI IO are integrated. Next shared refresh owner: bounded separate download worker, generation leases and periodic stop guards. No new APK; physical acceptance pending.

- #220 merged `607b5c740d905b1716a9d8f641bfb5d8e238a41b`; both exact-head checks passed. Shared refresh ownership integrated. Next idle selection transaction and quick-start identity guard. Signed 2.1.7 unchanged.

- #221 merged `93e9be37edf6b25ab9e83efdb6d3a4a53fd2f816` after both checks passed. #222 profile transaction checks pending; next app picker draft stacked on #222. Existing signed 2.1.7 unchanged.

- #222 merged `547194e1f3b26f21c37fb8179b87524fa3fb01a3` after both checks passed. #223 compile failure in GameScreen fixed; repeat checks pending. Scenario/schedule guard slice stacked on the corrected #223 head. Signed 2.1.7 unchanged.

- #223 and #224 merged after both exact-head checks each passed; merge trees matched checked heads. App picker and automation guards integrated. Next diagnostic/game/shield decomposition and reversible settings changes. Signed 2.1.7 unchanged.

- #225 merged `3ffa3724bbc3de08ad72a8cc4e542967f7121aaf` after both checks passed. #226 translation coverage failed; correction plus DNS queue cleanup and cooperative monitor stop guard submitted in same PR. Signed 2.1.7 unchanged.

- #226 and #227 merged after both exact-head checks each passed; merge trees matched checked heads. Next traffic snapshot and graph publication slice. Existing signed 2.1.7 unchanged.

- #228 merged `d5af669a2137966c4eb0e63090a77cb28f7c878c` after both exact-head checks passed; merge tree matched. Next home rendering state isolation. Signed 2.1.7 unchanged.

- #229 merged `3beea83323454a4a380030dc9c0d4c4b5bf6c7f7` after both exact-head checks passed; merge tree matched. Next catalog row reuse and narrow UI observation. Signed 2.1.7 unchanged.

- #230 row reuse checks pending. Startup maintenance and bundled asset installation slice stacked on its exact head. Existing signed 2.1.7 unchanged.

- #230 and #231 merged after both exact-head checks each passed; merge trees matched checked heads. Next ordinary subscription import and bounded response slice. Signed 2.1.7 unchanged.

- #232 merged `19ef990e6ccb6ac67bf4f97addefb7f46e2436c2` after both exact-head checks passed; merge tree matched. Next auto-plan parsing and store publication. Signed 2.1.7 unchanged.

- #233 merged `cf1956f2c09366cfdb8d1ee4d0d20f024c9115b4` after both exact-head checks passed; merge tree matched. Next authenticated protected-field reuse. Signed 2.1.7 unchanged.

- #234 checks pending. Auxiliary routing cache refresh slice stacked on its exact head. Existing signed 2.1.7 unchanged.

## 2.1.8 integration acceptance checkpoint

Repository comparison of signed 2.1.7 source `178746a4efe0e47e13f6705f1148f85e535e2519` to stacked #235 head `957cc105515ee14e7856d9fc40b9d6482af6fb0b`: 43 commits ahead, 0 behind, 90 changed files (81 app, 8 docs, 1 changelog); no Lite, TV, native or workflow changes in that range. #216–233 are merged. #234 PR checks 46497933463 PASS, Android startup 46497933294 pending; #235 runs 46498620192/46498620177 pending at checkpoint. Candidate PR adds version 293, current docs and automatic full showcase on version/build changes. Merge dependencies in order only after exact-head checks. No new signed artifact or hardware acceptance. Main protection reports false; repository admin/provenance work remains. Full acceptance matrix and residual risks in [2.1.8 notes](releases/v2.1.8.md).

## 2.1.8 publication and maintainer feedback — 2026-11-30

PRs #234–236 merged after exact-head checks. #236 candidate head `24a9305a7223b74d91fb57e6e4ee772359c69b4c` passed 46499729583, 46499729617, 46499729651 and 46499729783; merge tree matches. Main CI 46502024781 and author-signed publication 46502467977 passed. Maintainer reports all physical checks work; scope and per-scenario measurements were not supplied. Record positive device feedback, not independent exhaustive verification. Rust promotion remains pending; no stable metadata change. See [2.1.8](releases/v2.1.8.md).

- #237 documentation merged `76d2f59a7033372f48bd55a6cee3fa6b9bcdcca6` after PR checks 46505548924 passed; merge tree matches. Approved Vitrum Intelligence roadmap and I1 Smart Connect implementation submitted. Signed 2.1.8 unchanged.

- I1 #238 corrected head `f5a885b62e71c1825a4a117c6829130722073e2b` checks pending. I2 Smart Failover advisory stacked on it; existing automatic switch policy unchanged. Signed 2.1.8 unchanged.

- #238 merged `44cefacd7129eb4b4de99817e779f1b915d87450` after both exact-head checks passed; merge tree matches. I3 Smart Gaming stacked on #239 exact head; signed 2.1.8 unchanged.

- Intelligence #239, #240 and #241 merged after both exact-head workflows passed; compare results show no file differences from tested revisions. Merge commits: `fe59e39da2af030a727387a7ebe1845298649dc3`, `81e9c60781d452c8eb85bdd1064dc0cd8eb4ae3e`, `402aac6f1b899742d555bf62d43b4e28c957e66e`. I5 #242 submitted; I6 recommendations stacked on its exact head. Signed 2.1.8 unchanged. Integration and physical device acceptance remain open.

- #242 and #243 merged as `e39394910d3fd42cbe88a3c86e1287b367018df2` and `a6a41e0bb7bf9f3ba34345ca87d5afe4cac947e2` after both checks passed; merge trees match tested heads. JUnit XML from 46514637759: 646 passed, 5 skipped, 0 failed/errors; all 40 Intelligence cases passed. 2.1.9 candidate (294) adds gaming visible expiry, unified Home diagnostics and integration tests. See [candidate gates](releases/v2.1.9.md). Signed 2.1.8 and stable 2.1.1 unchanged; no physical acceptance or new APK yet.

## Post-2.1.9 checkpoint

Published signed testing pre-release on 2026-12-01; [official APK](https://github.com/lolokeksu09/Vitrum/releases/download/v2.1.9/Vitrum-2.1.9.apk), source `cfb7f21ea562b060315319d7641f9bd10c02ec86`, [release run 46586283143](https://github.com/lolokeksu09/Vitrum/actions/runs/46586283143) PASS. APK SHA-256 `b92529b2ac5e8a9f3a0962f6fe76fa6512c42828df43d0d0816710ef71979ffa`, 22708832 bytes; GitHub asset digest matches release notes. Existing author certificate verified by CI. Stable stays 2.1.1; physical acceptance pending.

Post-2.1.9 evidence lifecycle: a single atomic StateFlow generation owner now invalidates Home and Game snapshots even without another Compose state mutation. Smart Gaming sharing drops cached recommendations when observation stops; Home evaluates freshness using current time at publication and hides evidence in blocked/busy/switching/missing-socket states. Six additional JVM regression cases authored. No changes to probe requests, connection switching, native code, persisted data, or published artifacts. CI pending.

### Independent manual proof ownership

Follow-up to #245 (merged `3a02e01a375e5b594e23e7abf661516eabc3deb0`; exact-head checks 46589844729 and 46589844670 passed, merge tree matches). Separate manual HTTP request identity from the existing reactive session generation. An explicit recheck no longer advances the session token, resets Smart Failover hysteresis, invalidates the gaming batch, or discards Adaptive Monitoring evidence solely because the user requested a proof. Genuine connection invalidation retains the old shared behavior. Reject replaced requests and switching/frozen/demo states, preserve a fresh proof when an older invalidation callback arrives, and use the existing probe cancellation gate. Already-blocking socket calls remain bounded by existing limits; no added requests, scheduler changes, new endpoint, native/routing changes or persistence migration. Four JVM regression cases authored, including cross-feature evidence retention and real session invalidation. Exact-head CI and device tests pending; published 2.1.9 remains unchanged.

### Diagnostic cancellation and ownership

#246 merged `c85e193c59c28bb30df46edca48ad7fdba0c2085` after exact-head checks 46596085154 and 46596085390 passed; merge tree matches. Follow-up: diagnostic screen observes the existing reactive connection generation; single VPN speed measurement checks coroutine cancellation, transport identity and frozen/demo state during bounded socket IO, validates full selected-link identity before/after, and does not send a request if cancellation occurred during socket opening. Explicit cancel buttons for single speed and diagnostic report; keep operation busy until the previous coroutine finishes, with a cancellation-in-progress label. Wizard cancellation stops before the optional detailed check. Already-blocking platform/socket calls may drain under their existing limits; this is not immediate interruption, global probe serialization or a change to VPN routing, traffic caps or endpoints. Four new JVM regression cases authored. Exact-head CI and device acceptance pending; published 2.1.9 unchanged.

### Cooperative cancellation in detailed diagnostics

#247 merged `43bb69fe004a38179a97659b43e1e9f0f284a0a9` after both exact-head checks 46597464670 and 46597464717 passed; merge tree matches. Carry the original diagnostic owner and coroutine cancellation through the wizard, detailed server check, bounded port workers, existing direct-IP fallback and VPN HTTP probe. Stop taking new ports after cancellation and reject partial scans. Check ownership before subsequent DNS/TCP/TLS/isolated Xray phases and after bounded reads, preserve existing temporary-process cleanup. Validate full selected-link identity at operation boundaries, transport identity in the hot path. Six JVM regression cases authored, including cancellation before sending a request and owned process cleanup. Already-blocking DNS/TLS/socket operations may still drain under existing limits; no claim of immediate interruption. No new endpoints, scanning targets, port limits, VPN routing/native behavior, storage schema or TV/Lite changes. Exact-head CI and hardware acceptance pending; published 2.1.9 unchanged.

### Diagnostic projection cost

#248 merged `61c28d572396d0fc426ecc5286881dd0cb05a25c` after exact-head checks 46603707220 and 46603707286 passed; merge tree matches. Next slice reduces repeated calculations without changing ranking or security semantics: Health.rank uses a single pass over the existing window, does not build timeline dots or sort latency samples when a positive current ping is available, uses primitive latency storage otherwise, and preserves the exact historical median, formula and persisted 16-character SHA-256 prefix. Shield observes DNS inspection keys only while an inspection result exists, uses reactive connection invalidation plus the existing ten-second system refresh interval, and reads installer metadata once per Shield projection. Three additional JVM regression cases authored: rank parity across windows, persisted hash compatibility and conditional DNS observation. No new endpoints, polling frequency increase, schema, native, VPN/routing, TV/Lite or release changes. Exact-head CI, actual resource measurements and device acceptance pending; signed 2.1.9 unchanged.

## 2.1.10 integration candidate

#245–248 merged after exact-head checks. #249 exact head `d6b3cd6462ea309cd59b7c64f8eb6318da1207a3`: downloaded JUnit XML 677 total / 672 passed / 5 skipped / 0 failures/errors; archive digest verified. Other workflow steps still running. Stack version 295 and [acceptance notes](releases/v2.1.10.md) on #249; merge dependencies only after all applicable exact-head checks. Signed 2.1.9 and stable 2.1.1 unchanged.

## Privacy Shield action center — approved redesign

Signed 2.1.10 published on 2026-12-01 at `1cd91c54b77a9dd3bb606ab746a974d9208c6492`, release CI 46619513150 PASS, author-signed APK SHA-256 `aeea85560ad6ad37e2098e299cacdb56d89526c0b8dd7a8517cb7bd0f097e4ba`, size 22713232 bytes. Physical Rust and performance acceptance remain open. Next change is one integrated Shield redesign: plain-language status and prioritized recommendations on overview, score and technical details expandable; five grouped check categories, fixed header/tabs, explicit existing actions and battery settings link. DNS settings observations do not imply leak protection, unknown is never success, external direct-IP comparison retains separate consent. Existing probe targets and settings/routing remain unchanged. Timeline records completed network/ports, family HTTP, direct-IP comparison, DNS config and VPN visibility observations, compares only matching categories and retains last 12 sanitized entries in process memory; no disk migration, raw addresses, server identities or logs. RU/EN dictionary updated and five regression cases authored. CI and actual device UI acceptance pending. Current signed APK is unchanged.

## 2.1.11 release candidate

Shield #251 merged `536b0667e696d967299cff71af37f505572fb1c5` after both exact-head checks (46628766852, 46628766976) passed; merge tree matches. Verified JUnit artifact 15476897831: 682 tests / 677 passed / 5 skipped / 0 failures/errors; all 29 Shield tests passed. Prepare version 296 and [acceptance](releases/v2.1.11.md); final four CI gates and physical UI/Rust acceptance pending. Current signed APK remains 2.1.10.

## 2.1.11 published; Shield evidence consistency

#252 merged `b98a7d192ca299c6ca429464d934523a6989b0c7` after all four exact-head gates passed; merge tree matches. Signed testing pre-release published by 46632696480 with matching asset digest `e92f72a672268db448242ef73864d7981922e5605705a08b7f113da524ee627d`, 22723968 bytes. Stable remains 2.1.1. Follow-up fixes source-confirmed inconsistency: DNS config warning appeared inside Checks but not Overview. Project current inspection into overview as a non-scoring check; even known configuration does not establish leak resistance. Missing plain or encrypted route analysis stays unknown unless positive warning evidence exists. Two additional regression cases authored; CI and physical acceptance pending. No new endpoints, native, routing, persistence or TV/Lite changes.

## Shield diagnostic ownership

Shield network diagnostics now carry the captured connection owner through the existing port scan, direct-IP fallback, VPN-IP fallback and chained family probes. A direct-IP confirmation applies only to the session captured when the dialog opened; changed session, frozen/demo or switching state prevents obsolete work. Existing consent and targets unchanged. Cancellation is cooperative; already-started socket operations may drain. Four regression cases authored; local red/green execution not available. Exact-head CI and device acceptance pending.

## Shield auxiliary evidence

After #253 and #254 merged with identical tested trees, verified #254 JUnit artifact 15481787083 (SHA-256 2f91ee56eee716feef69750bc1794b5afed326dc581be55f5dce9f9df17a069f): 688 tests, 683 passed, 5 skipped, no failures/errors; all 35 Shield tests passed. Follow-up binds existing port ownership and root comparison observations to the exact source scan/trace using weak references, rejects stale scan and connection generation, and checks current ownership before each existing root read. No new root capability, command, network target, persistence or routing change. Four regression cases authored; local red/green execution not available; exact-head CI and device acceptance pending.

## Shield history clear boundary

After #255 merged with identical tested tree (`e60a9dbb4e1336b2e3df7d6be5cb1d9b1ff78eee`), verified JUnit artifact 15484855105: 692 tests, 687 passed, five skipped, no failures/errors; all 39 Shield tests passed. Follow-up makes history clear invalidate all earlier history writers, including chained IPv4/IPv6 results, without canceling the diagnostics themselves or discarding live results. The existing 12-result process-only limit is unchanged. Three regression cases authored; local red/green execution not available; exact-head CI and device acceptance pending.

## 2.1.12 integrated release candidate

#253–255 merged with identical tested trees. #256 exact head `6e88cbf1ad5683a172eb282561c1fccb9c887ae9` JUnit artifact 15486487621 digest verified: 695 total / 690 passed / 5 skipped / 0 failures/errors; all 42 Shield tests passed. Remaining #256 CI pending at preparation. Version 297 and [acceptance](releases/v2.1.12.md) stacked on #256. Merge only after dependency and all four candidate gates. Signed 2.1.11 and stable 2.1.1 unchanged; hardware acceptance remains open.

## Published 2.1.12; remove privileged features

Published 2026-12-01 at 13:21:02 UTC. [Official author-signed APK](https://github.com/lolokeksu09/Vitrum/releases/download/v2.1.12/Vitrum-2.1.12.apk), source `965c7b05c272d8be557fb3ad47ccc49a3491f21a`, [release CI 46654207902](https://github.com/lolokeksu09/Vitrum/actions/runs/46654207902) PASS. APK size 22726180 bytes, SHA-256 `aa1ce346e640136b1d98de3fcfbb04597bd826d6ca381db2be56df3b27b897ef` matches published asset metadata. Author certificate verified in CI. Stable remains 2.1.1.

Maintainer requested complete removal of privileged features from main Vitrum after signed 2.1.12 publication. Remove RootShell, BgRoot, PortOwners, VpnTruth, their settings/actions and ICMP elevation fallback. Keep ordinary app ping and reachability fallback, local port inventory, Android VPN visibility and system battery settings links. Old `rootOn` is not read, is deleted on normal preference save and remains excluded from backup import/export. Previously changed OS settings or external root-manager grants are not automatically reverted. Preserve package, signature, user data, VPN/routing, native runtime and TV/Lite. Remove obsolete tests only, retain nonprivileged regressions and add legacy backup/search coverage, source policy guard and updated showcase positive/negative checks. Source changes prepared; exact-head CI and device acceptance pending.

## 2.1.13 pre-publication test history

#258 initial CI identified a stale privilege reference in ProblemReport, removed in 361ebfdfa3ba6411871c1cb3e6f2a001181f2109. On that revision startup and showcase passed, source privilege guard passed; the full JVM suite failed the new search test because the substring `рут` appears in `маршрутизация`. The final revision distinguished explicit privilege queries from routing search. The signed build and outstanding device checks are recorded in the [2.1.13 release notes](releases/v2.1.13.md).

## V1 VPN Engine — connection observation ownership

V1 VPN Engine: source audit found that only advisory publication checked the HEAD observation owner; obsolete results could still modify health and automatic failover. Bind failure streak, ranking sample, failover admission and game samples/notification to the exact session, PID, connection token, server ID/link and socket. Skip obsolete samples and network-outage health entries; reset game buffers on owner change. Preserve threshold, candidate order, endpoints, TUN, DNS, routing, package, data and native backend. Six JVM cases authored; exact-head CI and physical ARM64 acceptance pending. No APK version change.

## V2 VPN Engine — transition admission

V2 VPN Engine: use atomic coalescing for configuration reload requests; reject obsolete switch admission before any state or notification mutation, keep the watcher alive when a queued target disappears, recheck candidate/recovery process liveness at final commit, and unify the existing network and Hysteria restart path. Preserve endpoints, TUN, DNS, thresholds, native backend and stored formats. Five reload regressions authored; exact-head CI and physical acceptance pending. V1 #263 merged c31d03e with identical tested tree; XML 684 tests / 679 passed / 5 skipped / 0 failures/errors (six V1 cases passed).

## V3 VPN Engine — traffic monitoring

V3 VPN Engine — traffic monitoring: unsupported UID counters no longer generate false speed/delta spikes; resume from a fresh baseline and accumulate nondecreasing session totals across counter resets. Use monotonic maintenance cadence and one session-owned publication boundary for speed, accounting and limit checks. Month totals and limit text use one coherent snapshot and ISO month keys; avoid arithmetic overflow in the 80% threshold. Serialize traffic saves. Preserve storage schema, sampling interval, endpoints, routing and native runtime. Eight regression cases authored and one existing test corrected. V2 #264 merged f091c5f; identical tested tree and verified artifact 16087844894: 689 total, 684 passed, five skipped, no failures/errors; all five new tests passed. V3 exact-head CI and physical acceptance pending.

## V4 VPN Engine — connection journal lifecycle

V4 VPN Engine — connection journal lifecycle: preserve partial log lines across polls without rereading them; use a bounded streaming cursor (1 MB per poll, 16 KiB per line) and discard oversized lines through their newline. Capture the active log EOF on clear so already-buffered and unread old records cannot repopulate the UI; reject obsolete reader/clear epochs before publishing or truncating. Retry transient I/O errors on the existing 800 ms cadence and reset the cursor only after successful rotation or observed file shrink/disappearance. Preserve 400-entry memory retention, 2 MB file rotation, existing parser/encoding, endpoints and runtime. Nine regression cases authored, exact-head CI pending; no device/performance claim. Same-length file replacement between polls is not identified by the cursor. V3 #265 merged 6499abd with identical tested tree; XML artifact 16091040031 SHA-256 a7fb9d04cad6b048083bd3d6f47b9cbfa8e2179302b61eed39803d011caa4393 verified: 697 tests, 692 passed, five skipped, no failures/errors.

## V5 — protected storage and backup

V5 protected storage and backup: share protected-field schema; prevent key creation during partial saves while any known protected ciphertext exists, including autoPlans. Export from one persisted snapshot, prefer authoritative autoPlans over cached plans, use legacy fallback only for absent preferences, and block export while restore is frozen. Validate startup collection payloads before replacement, reuse scenario decoder, reject numeric truncation/overflow and ensure bounded stream reads progress even when a provider returns zero bytes. Keep existing preferences keys, AES-GCM/PBKDF2 formats, v1/v2 backup compatibility, rollback path and networking unchanged. Eleven regression cases authored; exact-head CI and device restore acceptance pending. V4 #266 merged d69cf62 with identical tested tree; XML artifact 16090882648 digest da1f1aae64c7f91c5fbb0c85d37bfe52ff6995fb34c95a56007fb2bc82c751e3 independently verified: 706 tests, 701 passed, five skipped, no failures/errors; all nine V4 cases passed.

## V6 — traffic MVVM slice

V6 MVVM traffic slice: extract device traffic history observation and limit presentation into TrafficRepository/TrafficViewModel with a dedicated lifecycle-collected StateFlow. Keep shared settings mutation/rollback, observe history separately from limit edits, refresh the calendar date while subscribed, and derive UI thresholds from TrafficLimit rather than duplicated arithmetic. Limit input reflects accepted state; clear/save share a guarded boundary and respect frozen/demo state. Existing app-traffic diagnostic owner, preferences schema, routing and UI strings remain unchanged. Six presentation regressions authored; exact-head CI and device acceptance pending. V5 JVM artifact 16090872908 verified: 717 total, 712 passed, five skipped, no failures/errors; all eleven V5 tests passed.
