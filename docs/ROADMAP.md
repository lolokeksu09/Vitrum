# Vitrum modernization — active roadmap

Approved 2026-11-29. Scope: main Android app `:app` (app.rayclient) and shared repository governance only. Vitrum TV and Vitrum Lite are excluded from product work. Do not remove their files or alter their independent workflows. Baseline audit: commit b4b436a2090db4a6d99956b591b0e11c669b7e83.

## Execution contract
- One large coherent patch at a time, via PR. No unrelated dependency upgrades. Finish affected checks before merge; record actual revision, results and residual risk in HANDOFF.
- Preserve author certificate, package identity, user data, current Xray/TUN/DNS/failover semantics unless fixing a demonstrated defect. Explain migrations before applying. No root-required additions.
- CI is not physical VPN acceptance. No security/leak claims without runtime evidence. Keep existing focused/full JVM checks, R8 and emulator checks; no cosmetic-only patch before functional work.
- No publish/overwrite of previous APKs or tags. New signed candidates require the established release path. Promotion must not rebuild APKs.

## Post-V73 functional audit — V74–V78 integration and remaining acceptance

Baseline: [published 2.2.7](releases/v2.2.7.md) and [functional audit](FUNCTIONAL_AUDIT_2.2.7.md). V74–V84 are integrated in the signed 2.2.9 candidate; see [current evidence](releases/v2.2.9.md). V79–V83 repository checks and V84 automated signed build passed; physical acceptance and the pre-existing Shield wording follow-up remain open. The table records the original scope and remaining acceptance criteria, not unimplemented feature work. Reuse existing modules; no Lite/TV, root, package/signing or routing-semantic changes without a confirmed defect.

| Stage | Scope | Acceptance |
|---|---|---|
| V74 (integrated) | Manual subscription diff before apply | Added/removed/retained entries and metadata; cancel leaves catalog intact; stale proposal rejected; active-server and incomplete-response protections and automatic refresh unchanged. |
| V75 (integrated) | Optional persistent bounded recovery history | Privacy-safe categories/time only; retention, clear, restart and malformed-record tests; no server IDs, addresses or credentials; no VPN policy change. |
| V76 (integrated) | Draft route preview | Compare saved and draft rules using RouteExplain; UNKNOWN preserved; cancel does not persist or restart; explicit apply checks stale profile/rule ownership. |
| V77 (measurement completed; no proven bottleneck) | Performance profiling and targeted correction | Comparable repeated Android emulator baseline and physical ARM64 active-VPN measurements; identify bottleneck before editing; no inferred energy/FPS improvement. |
| V78 (integrated; physical gates open) | Remaining acceptance | Native ARM64 Xray/TUN and provider fixtures, cross-device backup, accessibility/TalkBack, and clear Gaming HTTP-vs-UDP labels; retain failed/NOT RUN gates. |

Performance baseline is incomparable with previous environment: Android 13 debug median per-run P95 frame duration 166.940 ms (three samples), not physical FPS. VPN data-plane acceptance for signed 2.2.7 still fails on translated Android 15; shell-only Xray execution exits 139. Diagnose before changing runtime or weakening tests. Release/stable promotion remains a separate maintainer gate.

## Sequential patches
| Stage | Status | Scope | Acceptance |
|---|---|---|---|
| 1. Repository & Release Hardening | In progress | Release source/asset binding, immutable publication policy, CI and translation gate, build status, docs; branch/tag settings and dependency provenance | Negative tests reject changed SHA/APK/existing release; CI green on exact head; admin-only controls recorded |
| 2. Secure Data & Persistence | In progress | Complete portable backup including networkServerPolicy and AutoStore; versioned schema and transactional restore; stale subscription response/deletion race; encrypted snapshot consistency | Cross-key restore, interrupted write, malformed backup, deleted subscription races; backwards compatibility |
| 3. VPN Engine Refactoring | In progress | Single session state machine, cancellation, Xray process lifecycle, native ownership; evaluate Rust JNI and Core Manager with real device compatibility gates | Existing route semantics preserved, generation/rollback tests, real ARM64 checks before dynamic core rollout |
| 4. Kotlin MVVM Architecture | In progress | Screen ViewModels, StateFlow, repositories, use cases, structured concurrency; gradual replacement of AppState | Lifecycle/cancellation/recreation tests and no regressions |
| 5. Functional & Performance Upgrade | In progress | Bounded network input, diagnostics evidence, deduplicated probes, storage/log limits, actual CPU/RAM/battery profiling | Measured comparable scenarios, bounded operations, regression tests |
| 6. Premium UI/UX & Release | In progress | Existing design system, accessibility, localization debt, real screen states and release preparation | Real screenshots and UI checks; physical device acceptance, author-signed APK and digest |

## V86 — subscription preview acceptance (candidate)

The manual subscription review warned about removal of the selected server but still enabled Apply during an active or transitioning VPN. Disable Apply before dispatch when the prepared diff removes the selected server and the catalog reports connected/route-busy; the existing authoritative owner still revalidates snapshot, route, refresh and storage at commit. A disconnected ready preview and active previews that retain the selected server remain applicable. Add JVM policy regression and real debug-only synthetic dialog checks (disabled/enabled, cancel, no network or disk mutation). Pending exact-head CI; actual provider flow and physical VPN remain NOT RUN. No version bump or signed build.

## Stage 1 known residual work
- Repository settings: protect main and release tags, require checks, enable immutable releases where available; admin permissions may be needed. No destructive changes to existing releases.
- Pin action revisions and Gradle wrapper checksum to verified upstream values; generate SBOM and audit dependency provenance, not guessed pins.
- Translation baseline is existing extractor debt from PR #167 (112 candidates, including demo/search text); gate new and removed entries. Triage and remove entries as translations or extractor fixes land. Do not inflate baseline to make CI green.

## Evidence
Prior audit: PR #167 head a363a86db0805870bcda488e472b547f563eb286 passed run 46257813306 in 5m20s; merge b4b436a has no separate checks. 2.1.1 stable, 2.1.2 signed pre-release; no physical acceptance of 2.1.2. This roadmap is the single active plan; historical plans are reference only.

## Integration checkpoint
PRs #168–#187 are merged. Last pre-release-preparation integration commit: `69137330fa2fb1fd6351899f5ec69adaabe807da`. 494 tests / 489 passed / 5 skipped / 0 failures or errors from exact PR #187 head `856b9b7`; emulator startup/relaunch also passed. All six modernization areas have implementation changes, but the remaining acceptance items in the table are not closed by this evidence. Historical checkpoint: 2.1.3 was subsequently published, followed by 2.1.4. Physical ARM64 VPN/data acceptance and comparable performance measurements, repository admin controls, provenance and remaining architecture debt stay open.

## Post-2.1.4 modernization — approved 2026-11-30

Baseline: published signed v2.1.4, commit `c5fdf42a57a5b5eeb179178fcc5a777c5ea076e6`, release CI 46362710326 (496 tests, 491 passed, 5 skipped, no errors). Main app only; no TV/Lite changes. Existing execution contract remains in force. Do functional work first.

| Patch | Status | Scope and acceptance |
|---|---|---|
| 1 — shared server probe runtime | Merged #194, 499 tests / 494 passed / 5 skipped; startup PASS; physical pending | Pinger, ServerProbeEngine, ProbeWorkers. All three measurement types use ordinary and sanitized JSON plan sockets, retain bounded native processes and serial throughput; setup errors are not measured loss; regressions exercise auto-only and mixed lists. Verify actual Xray configs and physical JSON latency/speed/game. |
| 2 — task ownership and evidence | Merged #195, 503 tests / 498 passed / 5 skipped, startup PASS; physical pending | Progress, cancellation, bounded DNS, method/timestamp-aware results, stale result rejection, safe release of leases; preserve old samples on cancellation; test cancellation/restart/race. |
| 3 — catalog and data | Merged #196, PR checks and startup PASS; physical pending | Per-server/subscription comparison, safe plan details, refresh status, GeoIP candidate CIDR diagnostics and secure validation. Do not relax allowlist without evidence; verify actual candidate and negative test. |
| 4 — VPN/routing/diagnostics | Merged #197, PR checks and startup PASS; physical pending | Session-specific permission and diagnostic result ownership, rule conflicts/order, route/DNS observation and recovery; no unexplained semantic changes. |
| 5 — architecture/performance | Merged #198; PR checks/startup PASS; physical profiling pending | Split AppState/settings/service responsibilities with MVVM/StateFlow, bounded work and durable data. Profile CPU/RAM/battery on ARM64. Rust candidate remains opt-in until runtime parity. |
| 6 — UX/accessibility | Merged #199; PR checks/startup/showcase PASS; full TalkBack and physical QA pending | Preserve Graphite/Emerald, Manrope, logo and four tabs. Compact Home, catalog, routing and diagnosis; test 150%/200% font, light/dark, RU/EN, TalkBack and real navigation. |
| 7 — signed release | 2.1.5 preparation; signing/publication pending | Existing author certificate and exact main SHA, full CI, signed APK acceptance, physical ARM64 checks and backup migration. No stable promotion without acceptance. |

Patch 1 deliberately keeps TCP/ICMP and HEAD VPN behavior, existing probe URL/limits, ranking policy and VPN/TUN/DNS semantics. Cancellation, freshness metadata and full runtime tests are later gates, not claimed complete.

Patch 2 first delivery: token-owned cooperative cancellation, progress and bounded in-memory batch history with method/time, bounded probe-only DNS, preserve unmeasured ping values and other servers during HEAD VPN. Already-started network calls drain under existing limits; cancellation does not interrupt the live VPN. Game/speed show only the current batch. Per-server durable method-specific statistics and precise stale-plan publication checks remain follow-up acceptance work.

Patch 3: ordinary/auto filter, up to four selected catalog rows for comparison, safe plan counts/strategy, transient per-subscription refresh status, detailed GeoIP validation stage and numeric rejected CIDR. No changes to reserved CIDR policy or active VPN semantics. Actual upstream rejected file still needed to diagnose compatibility; status/history transient, per-server method-aware persistent history still open.

Patch 4 first delivery: single-use permission ownership, no automatic toggle of an existing VPN from connect-only triggers, report and speed session ownership, stale rule-save feedback. Add bounded, advisory literal domain/IP/port overlap warnings (same-kind, different action) and invalidate DNS inspection on visible settings/session changes. Actual DNS/routes and physical recovery remain open.

Patch 5 first delivery: move catalog/rule/profile codecs and protected snapshot preparation into AppStatePersistence; parse fields independently and reject writes after unreadable catalog/routing fields; use one Keystore lookup per protected snapshot. Settings effects require successful snapshot preparation. SharedPreferences apply remains asynchronous; no migration or runtime speed claim. ARM64 profiling and Rust parity remain open.

Patch 5 second delivery: bounded random-access GeoTags index (64 KiB read buffer, four cached indexes), reject truncated envelope rather than trust partial labels; DNS configuration inspection runs on IO dispatcher with cancellation and result ownership. Add synthetic large sparse-file and malformed-index regressions. Real asset parity and physical profiling remain required.

Integration: #198 merged as `ad11973d5ddbd4afef65c6e422b8f35b3ff12838`; #199 merged as `457a6cd8d6e112a752139c0f2b796783c31990c7`. Exact #199 head `ab3b47e96b1cd623b5f486a16639466118528253` passed runs 46384347376, 46384347279 and 46384347265. Integrated main CI 46387197867 passed. Release candidate 2.1.5 / 290; signing and physical gates pending. No stable promotion.

## Post-2.1.5 refactoring — approved 2026-11-30

Baseline signed v2.1.5 (290), source d805e9cd5745534ce173dccecec9549f76477359, release CI 46393234929, APK SHA-256 533f2acb0422a578462e3ae84c56625be6955c17747329b0712573ac9f79f71e. Stable 2.1.1 remains unchanged. Scope main app only, no TV/Lite. Preserve package, certificate, stored data schema and valid network semantics. No broad rewrite or unnecessary Gradle modules. Each patch requires exact-head PR checks, startup where applicable, tests and documented residual risk.

| Patch | Scope | Acceptance |
|---|---|---|
| R1 | Consolidate duplicate SettingsRepository mutations and existing codecs; inventory dead code with actual references | First delivery: 44 scalar setters, same validation/effects, nested profile codec; tests and CI pending |
| R2 | AppState responsibilities, SettingsUiState snapshots, repository ownership and StateFlow | Preserve keys, effects and ordering; frozen/rejected writes, profile transitions, process lifecycle |
| R3 | RayVpnService split platform adapters/session lifecycle/native process ownership | Generation, cancellation, recovery and no route/DNS/TUN semantic change; ARM64 acceptance |
| R4 | Shared probes, diagnostics, evidence and durable statistics | Explicit method/session freshness; bounded history; cancellation and stale plan regressions |
| R5 | Data and backup repositories, atomicity/error recovery | Preserve current format, verify encrypted backups and upgrade/restore; migration only after documented impact |
| R6 | Compose screen decomposition and reusable UI primitives | Same UX, state ownership, screenshots, navigation, RU/EN and large fonts |
| R7 | Native/Rust parity and measured performance | C production until ARM64 parity, lifecycle, FD, recovery and page-size checks; comparable resource measurements |
| R8 | Signed candidate and regression acceptance | Exact main SHA, full CI, existing author certificate, digest, physical device/backup QA; no stable promotion without acceptance |

R1 does not change validation rules, effect mapping, save failure semantics or public interfaces. Existing memory mutation on save failure is intentionally retained until R2/R5 can verify a transactional design. Do not remove code merely because static text search finds no callers (manifest, reflection and JNI may reference it). Smart Connect/Intelligence features follow the refactoring, not part of R1.

R1 merged #201 as `ff9cb58840bfbc50b04891945d2fc3c926a79c69`; exact head fbddbaa passed PR checks 46395545285 and Android 13 startup 46395545416. R2 #202 verification pending. R3 first independent delivery: foreground notification/platform adapter, config preparation without session publication, pure traffic sample calculation. Service remains owner of generation lock, native process, TUN and scheduling. No changes to existing counter policy, DNS resolution, socket or config publication order; physical ARM64 checks pending. Merge R3 only after R2 and integrated checks.

### R8 integration candidate — 2026-11-30

R1 #201 merged ff9cb588; R2 #202 merged 378b2388 after exact integrated head 01463ba passed PR checks and Android 13 startup. R3–R7 are integrated in a single release-preparation PR to avoid repetitive serial CI; preserve all source commits and run full checks on the combined head before any merge. Independent PRs #203–#207 remain open until the combined gate passes. R6 first compile failed on file-private NetworkServerPicker; corrected in 7f51c742. R8 proposes version 2.1.6 / 291; no publication or stable promotion yet. Remaining acceptance: actual ARM64 VPN/restore, durable method-specific statistics, general AppState transaction, deeper lifecycle/state migration, Rust parity and profiling. This is the first refactoring delivery, not completion of every roadmap objective.

## Post-2.1.7 closure audit — 2026-11-30

Baseline signed pre-release v2.1.7 (292), source `178746a4efe0e47e13f6705f1148f85e535e2519`, build 46428992498, APK SHA-256 `e24616299f6c6bf58c2e52d62645c31043788e3c7622d1194e5fbbc470fee886`. Stable remains 2.1.1. Historical snapshots remain references, not extra active backlogs.

| Area | Delivered at baseline | Remaining work |
|---|---|---|
| Release/governance | Immutable source binding, author signer, digest and pre-release publication | Repository settings/protection, immutable releases, verified action/wrapper pinning, SBOM, translation debt |
| Data/persistence | Encrypted v2 backup, staged restore/rollback and protected-field preparation | General AppState transaction and AutoStore/catalog atomicity; device Keystore/power-loss/restore acceptance |
| VPN engine | Session ownership, isolated process lifetime and Rust Release without legacy libspawn.so | Actual ARM64 TUN/Failover/reconnect/kill switch/DNS/routes and 16 KiB, C source retirement only after parity; dynamic core evaluation is not an approved rollout |
| MVVM | Six screen slices, lifecycle StateFlow, repositories | Retire compatibility AppState by feature; structured cancellation of underlying blocking workers; lifecycle/device acceptance |
| Functional/performance | Shared probes, bounded history/geodata/network inputs | Durable method statistics, precise stale plan checks, actual rejected GeoIP sample, CPU/RAM/battery profiling |
| UI/UX | Adaptive screen primitives and 17 prior emulator captures, Settings decomposition | Full TalkBack, real physical light/dark/RU/EN/font matrix, exact 2.1.7 navigation/visual QA |
| R8/publication | Signed 2.1.6 and Rust 2.1.7 pre-releases | Signed APK upgrade/backup/physical acceptance and stable promotion; no previous tag or APK overwrite |

Next functional slice: additive optional method ID in existing bounded health.json rows for HEAD, QUICK, MONITOR and GAME, legacy/unknown IDs remain unknown. Server comparison shows method, sample count, success fraction, median successful latency and last sample time for the same 24-hour snapshot. Aggregate ranking and network behavior unchanged. Batch best-server selection revalidates the captured auto-plan after workers complete. This is not yet TCP/ICMP/VPN or speed history, nor a globally atomic stale-publication guard. Three new JVM cases; exact-head CI pending. No TV/Lite changes. Do not mark the remaining gates PASS without evidence.

### Settings submission rollback slice

#216 merged `f0e8e3be48064abe487561e0d4d01eac95ab5a00`; exact-head PR checks 46432113434 and Android startup 46432113633 passed. Next: settings repository reversible edits, including composite scenario/root/fragment changes, scenario rows, network policy and trusted Wi-Fi. Failed or throwing snapshot submission restores touched values and suppresses service effects; preview changes remain in memory only. Active profile snapshot is staged before encryption and published after preference submission. No changes to persisted keys/format; no claim of disk commit durability (`apply` remains asynchronous), global AppState/AutoStore atomicity, template/legacy direct caller rollback or concurrent isolation. Existing regression tests updated to assert the new contract. CI pending.

### Catalog transaction integration

#217 merged `588cdb6c9b7d7155e86df42033b645ed3915dc09`; checks 46433772364 and 46433772377 passed. #218 standalone checks 46434961933 and 46434961987 passed. Integrated #217 and extended #218 with shared ordinary catalog commit (import/delete, refresh, URL move, JSON enable), stable selection, duplicate-link removal and failure status. Two additional projection regressions; integrated-head CI pending. No new APK. Remaining: ordered IO ownership, favorites/sort/selection and other direct AppState writers, actual Keystore/disk failure acceptance.

### Ordered catalog IO follow-up

Stacked on integrated #218 head `e81ef698c235cef02e50d4558f21ffe57014fdfe` while its checks run; merge only after #218 and exact integrated checks. Move catalog UI edits and refresh requests to one process-scoped bounded FIFO worker (32 pending operations); keep accepted edits across Activity recreation, not process death. Sort and favorites use the reversible settings mutation boundary. URL move confirmation is revalidated at execution. Do not retain Activity or write command secrets to disk. Network downloads remain existing worker paths and share the existing AppState monitor; this is not global serialization, process-durable jobs or a guarantee of zero UI lock contention. Two focused queue regressions; CI pending. VPN server selection and other direct writers remain follow-up work.

### Shared subscription refresh ownership

#218 merged `39135eed50c02ac6c94f3fd9db0a861b0234fc5b` after checks 46437173118/46437173496; #219 merged `7d48b15d5fbba856e8f67a6a5c21b63e37fda662` after checks 46438363364/46438363393. Both merged trees match tested heads. Replace per-subscription manual threads with a separate bounded single download worker; manual/periodic jobs share generation-specific leases. Count queued work immediately, release in finally and reject overflow visibly; periodic execution remains attached to WorkManager. Check stopped/disabled state before network and catalog publication, including fallback and JSON. Three lease regression cases. Blocking calls can still drain under existing socket limits; process death drops manual queue; direct legacy callers and broader cancellation remain follow-up. No change to schedule, URL policy, VPN semantics, stored format or release APK. CI pending.

### Idle server selection and home mutation boundary

#220 merged `607b5c740d905b1716a9d8f641bfb5d8e238a41b` after exact-head checks 46442800823 and 46442800815 passed. Share idle server validation/rollback between manual choice, quick connection and idle network policy selection; only an accepted save authorizes the new choice. QuickStart carries the measured link in memory so the queued request cannot match a different link under the same ID; reuse it for the permission gate. Home kill-switch edits use reversible compound mutation. Three new JVM cases. Active manual switching/failover and service session locks remain unchanged; no global isolation guarantee or physical VPN acceptance. Existing async preference submission remains async. Exact-head CI pending.

### Routing profile transaction slice

Stacked on #221 while its checks run. Stage activate/create/copy/rename/delete in RoutingProfileCatalog; preserve outgoing draft and rule identity, use the existing reversible SettingsMutation boundary to restore touched values after rejected submission. Routing flags, presets, rule edits and bank confirmation use the same boundary. A failed rule save keeps its editor open and a failed scenario profile change does not request reload. Four new JVM cases. App-selection dialog draft/save path, other legacy writers, global disk durability and physical VPN acceptance remain open. No schema or VPN engine change. Merge only after #221 and integrated checks.

### App routing picker transaction

#221 merged `93e9be37edf6b25ab9e83efdb6d3a4a53fd2f816` after exact-head checks 46444845908/46444845721. Stack on #222 while its checks run. Move app picker edits into RoutingViewModel draft; only explicit Done submits, dismiss cancels. Validate unchanged mode/list and frozen state, preserve unlisted package selections, rollback on rejected submission and keep draft for retry. Query launchable apps off UI thread, separate plain content and show loading/error/empty states. Four JVM regression cases; exact-head CI and actual picker/device acceptance pending. Existing app mode semantics, keys, VPN engine and next-connect application remain unchanged. No new APK.

### Scenario and schedule guard slice

#222 merged `547194e1f3b26f21c37fb8179b87524fa3fb01a3` after exact-head checks 46445840669/46445840823. #223 initial compile failed on the old GameScreen AppPicker call; fixed at `f31b0c4638736be49325f435598c6607acc87ab6`, new CI pending. Stack this slice on that fix. Scenario template submits one reversible edit; reject frozen/preview/disabled execution, abort scenario VPN action if requested profile/idle policy selection fails. Marshal connectivity callbacks to the service main handler and reject stale callbacks after teardown. Schedule worker checks stopped/disabled/frozen/preview and valid distinct bounds before dispatch; existing WorkManager timing and VPN intent semantics preserved. Two focused JVM cases; physical lifecycle/schedule acceptance and exact-head CI pending. No new APK.

### Diagnostic, shield and game decomposition

#223 merged `94acf4339ff54b4b665d910f69cbba9d6d38abb9` after checks 46447319813/46447319920; #224 merged `896f7e8604fb5b81f4c137c4c8ec184872aeaf30` after checks 46447616473/46447616491. Merge trees matched tested heads. Split diagnostic/shield/game repositories and ViewModels into separate feature files without changing public wiring. Route game preferences and shield strengthening through reversible submission; reload/clear measurements/success counts only after accepted edits. Include selected link in speed session identity. Two regression cases. Existing probe engine cancellation, live game probe ownership, physical VPN/device acceptance and full disk durability remain open. No schema, engine or release change. CI pending.

### Probe resource and cancellation bounds

Stacked on #225 pending checks. Own game CONNECT socket before handshake; close on exceptions and truncated headers. Reuse bounded HTTP reader for game handshake and samples. Check cancellation between HEAD retry/warm-up, game samples/reopen, speed reads and isolated socket readiness waits; existing ProbeTasks still reject cancelled publication and retain lease through cleanup. Enforce exact application-level speed body byte cap (not wire traffic cap). Five focused regression checks including strengthened existing byte limit. Blocking native/DNS/socket reads can still drain until timeout; no hard cancellation or device cleanup guarantee. No engine, endpoints, schema or release change. CI pending.

### Probe CI repair and DNS worker cleanup

#225 merged `3ffa3724bbc3de08ad72a8cc4e542967f7121aaf` after exact-head checks 46449670818/46449670800. #226 original PR run 46450852581 failed translation coverage (`Game.kt|Отменено`); Android startup 46450852288 passed. Add missing English translation, queue actual cancellable DNS tasks instead of completion-service wrappers, remove cancelled queued jobs and allow idle resolver threads to expire after 30 seconds. MonitorWorker passes cooperative stopped/enabled guard through the existing batch ownership path. Two additional DNS regression cases; new exact-head CI pending. Platform DNS already running may remain blocked; no measured CPU/RAM improvement or physical acceptance claimed.

### Catalog projection work reuse

Stacked on #226 exact head `4d88ab154338c415b43c505eaf7cdbe419f66bdc` while checks run. Resolve history once per unique link per projection (including absent history), use the same aggregate rating formula with that summary, and reuse each comparison row for the filtered list instead of rebuilding it. No retained cross-projection link cache. Default dispatcher projection checks cancellation before each history lookup. Three focused regressions cover lookup count/row identity, cancellation, and rating parity. No change to ordering, filters, persistence, VPN or release. Runtime CPU/RAM/recomposition measurements and physical acceptance remain pending.

### Traffic projection and graph publication

#226 merged `d06971b49050523796f1cedbf3c885c881855e1f` after checks 46465752340/46465752580; #227 merged `df9b1eac502e6c5ed547bb3c4d1f31422b896ac1` after checks 46466378672/46466378670. Merged trees matched tested heads. Publish the paired speed samples and session total through one mutable snapshot under the existing Speed writer boundary; preserve 40 samples. Traffic settings read one coherent overview per tick/date rather than repeated independent reads of day/week/month, mobile split, chart and limit. Two focused regressions. No sampling frequency, counter arithmetic, storage format, retention, VPN or release changes. Exact-head CI and runtime recomposition/CPU/RAM measurements pending.

### Home render-state isolation

#228 merged `d5af669a2137966c4eb0e63090a77cb28f7c878c` after checks 46468008890/46468009000; merged tree matched tested head. Keep one lifecycle-aware HomeUiState collection and derive independent chrome, elapsed, traffic and access evidence projections. Read high-frequency timer and traffic values only in their restartable child scopes, preserving existing labels, layout, actions and evidence expiry. Two JVM projection regressions; exact-head CI and device recomposition/CPU/RAM measurements pending. No new timers, network calls, storage or engine changes.

### Catalog row identity and narrow UI observation

#229 merged `3beea83323454a4a380030dc9c0d4c4b5bf6c7f7` after checks 46479544689/46479544600; merge tree matched exact tested head. Reuse equal CatalogRow instances from immediately preceding projection during active subscription, never reuse changed link/stats/selection or removed rows. Isolate probe progress collection to notice and comparison collection to composed menu content. Add lazy content types without changing keys or ordering. Two regression tests. No changes to VPN, storage, release or link parsing; existing per-row remembered metadata remains. Runtime skipping, memory and large-subscription measurements not yet observed; CI pending.

### Startup maintenance and bundled asset installation

Stacked on #230 exact head `2eae3bc9607f7990a2a0e57fb7536f2f5b8433a1` while checks run. Retain successful startup maintenance submission in RootViewModel across configuration recreation; new Activity owner/process still submits, settings-triggered scheduling unchanged. Skip startup maintenance in preview/frozen state. Initial asset extraction streams through the existing atomic same-directory file replacement primitive; interrupted/empty new copies are not published, existing assets are preserved. Four JVM regressions. Synchronous critical AppState initialization remains; no measured cold-start improvement or automatic repair of old partially copied assets. Exact-head checks and physical rotation/startup acceptance pending.

### Subscription import work bounds

#230 merged `a0ddd595a7a723b25996066f892977f649954404` after checks 46483081859/46483081904; #231 merged `3c0e087d82f521550827c7d5930d558040cf116d` after checks 46484371060/46484371240. Merge trees matched tested heads. Ordinary refresh scans line sequences, deduplicates before expensive link parsing, parses outside the AppState monitor and resolves stable IDs from live state at commit. Existing 2 MB / 6 MB response limits and 60 s total deadline use the shared bounded reader with monotonic clock and cooperative guards. Close primary connection before fallback and close auxiliary downloads. Four regression cases. No streaming Base64/JSON decoding, no immediate socket cancellation, no measured CPU/RAM reduction. Exact-head CI and actual large-subscription acceptance pending.

### Auto plan processing and store publication

#232 merged `19ef990e6ccb6ac67bf4f97addefb7f46e2436c2` after checks 46490734965/46490734976; merge tree matched tested head. Avoid JSON string round trips for sanitizer copies and storage export copies, retain independent nested JSON trees. Resolve reference tags with a set and find only the first matching fallback in original outbound order. Add cooperative cancellation to JSON depth scan/config/outbound processing (JSONArray construction and individual recursive copies remain synchronous). AutoStoreState stages one map-pair owner and publishes it by reference after accepted persistence, avoiding clear/putAll and extra filter map; encryption and storage format unchanged. Four regressions. Exact-head checks and physical device performance/Keystore acceptance pending.

### Authenticated protected-field reuse

#233 merged `cf1956f2c09366cfdb8d1ee4d0d20f024c9115b4` after checks 46494456226/46494455978; merge tree matched. Ordinary settings and catalog saves authenticate existing AES-GCM fields with one fresh Keystore lookup, reuse ciphertext only for exact unchanged plaintext, seal changed/missing/legacy fields with new IVs, reject unreadable ciphertext or wrong preference types before submission. No long-lived key/plaintext cache; startup and backup collection use a local lazy opener. Decryption never generates a new key. Restore retains its explicit full sealing path. Four JVM regressions. Unchanged ciphertext avoids redundant encrypted preference changes; authentication adds decryption work, no net CPU/time or disk-write count claim. Existing apply/commit boundaries unchanged. Exact-head CI and device Keystore/failure tests pending.

### Auxiliary routing cache refresh

Stacked on #234 head `378d961c054e5ca92a138a905c6f74ce69ac4e02` while checks run. Serialize ASN refreshes separately from cache readers, use bounded response reads and disconnect HTTP connections, stage refreshed entries and atomically replace the file before publishing memory. Skip unchanged writes, retain previous entries on failed downloads and previous cache on failed writes. Automatic whitelist refresh uses atomic replacement and verifies current enabled/frozen/preview state; whitelist cleaning scans one line sequence preserving order and duplicates. Five regression cases. No change to CIDR/domain validation, routing selection or storage format. Exact-head CI and device tests pending.

## 2.1.8 integrated candidate gate

See [2.1.8 candidate](releases/v2.1.8.md) for audited PR inventory, targeted review, release scope and acceptance matrix. Baseline 2.1.7; #216–233 merged, #234–235 pending at preparation. Prepare version 293 and require PR checks, startup and full showcase on the candidate. Keep Rust promotion pending, stable 2.1.1 unchanged. This checkpoint does not close the six roadmap areas: remaining global AppState writers and disk durability, actual Keystore/backup restore, native/TUN parity, cancellation of already-blocked operations, full accessibility/device/resource tests, branch/tag protections, verified dependency provenance and translation debt. Do not publish or promote based on these notes.

### 2.1.8 publication checkpoint

All #216–235 merged; release PR #236 passed all four checks and merged as `8416dc541c8b42351a867694849afc41a449dc1c`. Main CI 46502024781 and signed release 46502467977 passed. 2.1.8 published as testing pre-release. Maintainer reports successful physical operation (2026-11-30); detailed Rust matrix and comparable resource evidence still unknown. No APK, tag, stable metadata or acceptance JSON changes in this documentation follow-up.

## Vitrum Intelligence — approved next feature phase

See [VITRUM-INTELLIGENCE.md](VITRUM-INTELLIGENCE.md). I1 Smart Connect extends the existing Home auto-pick and probe owner, rather than introducing a second VPN or probe engine. I1–I6 are integrated in main; candidate verification and physical acceptance remain open. Existing signed 2.1.8 unchanged; full Rust acceptance remains open.

- Intelligence I2: read-only Smart Failover advisory with two-sample hysteresis and session-bound evidence. Stacked on corrected I1 head `f5a885b62e71c1825a4a117c6829130722073e2b`; no change to automatic switch behavior. See VITRUM-INTELLIGENCE.md.

- Intelligence I3 Smart Gaming: complete-series recommendation, loss/jitter/latency-spike ranking, target/route freshness and explicit selection. Existing test limits unchanged. See VITRUM-INTELLIGENCE.md.

- Intelligence I4: bounded opt-in background monitor adaptation; I5: current-session local HTTP findings; I6: contextual recommendations and explicit navigation/recheck. #239–241 integrated; I5/I6 require successful exact-head checks and physical acceptance before release qualification. See VITRUM-INTELLIGENCE.md.

- I5/I6 merged after exact-head checks. [2.1.9 candidate](releases/v2.1.9.md) adds integrated expiry and UI cleanup; release qualification pending.

## Post-2.1.9 lifecycle hardening

Post-2.1.9 evidence lifecycle: a single atomic StateFlow generation owner now invalidates Home and Game snapshots even without another Compose state mutation. Smart Gaming sharing drops cached recommendations when observation stops; Home evaluates freshness using current time at publication and hides evidence in blocked/busy/switching/missing-socket states. Six additional JVM regression cases authored. No changes to probe requests, connection switching, native code, persisted data, or published artifacts. CI pending.

### Independent manual proof ownership

Follow-up to #245 (merged `3a02e01a375e5b594e23e7abf661516eabc3deb0`; exact-head checks 46589844729 and 46589844670 passed, merge tree matches). Separate manual HTTP request identity from the existing reactive session generation. An explicit recheck no longer advances the session token, resets Smart Failover hysteresis, invalidates the gaming batch, or discards Adaptive Monitoring evidence solely because the user requested a proof. Genuine connection invalidation retains the old shared behavior. Reject replaced requests and switching/frozen/demo states, preserve a fresh proof when an older invalidation callback arrives, and use the existing probe cancellation gate. Already-blocking socket calls remain bounded by existing limits; no added requests, scheduler changes, new endpoint, native/routing changes or persistence migration. Four JVM regression cases authored, including cross-feature evidence retention and real session invalidation. Exact-head CI and device tests pending; published 2.1.9 remains unchanged.

### Diagnostic cancellation and ownership

#246 merged `c85e193c59c28bb30df46edca48ad7fdba0c2085` after exact-head checks 46596085154 and 46596085390 passed; merge tree matches. Follow-up: diagnostic screen observes the existing reactive connection generation; single VPN speed measurement checks coroutine cancellation, transport identity and frozen/demo state during bounded socket IO, validates full selected-link identity before/after, and does not send a request if cancellation occurred during socket opening. Explicit cancel buttons for single speed and diagnostic report; keep operation busy until the previous coroutine finishes, with a cancellation-in-progress label. Wizard cancellation stops before the optional detailed check. Already-blocking platform/socket calls may drain under their existing limits; this is not immediate interruption, global probe serialization or a change to VPN routing, traffic caps or endpoints. Four new JVM regression cases authored. Exact-head CI and device acceptance pending; published 2.1.9 unchanged.

### Cooperative cancellation in detailed diagnostics

#247 merged `43bb69fe004a38179a97659b43e1e9f0f284a0a9` after both exact-head checks 46597464670 and 46597464717 passed; merge tree matches. Carry the original diagnostic owner and coroutine cancellation through the wizard, detailed server check, bounded port workers, existing direct-IP fallback and VPN HTTP probe. Stop taking new ports after cancellation and reject partial scans. Check ownership before subsequent DNS/TCP/TLS/isolated Xray phases and after bounded reads, preserve existing temporary-process cleanup. Validate full selected-link identity at operation boundaries, transport identity in the hot path. Six JVM regression cases authored, including cancellation before sending a request and owned process cleanup. Already-blocking DNS/TLS/socket operations may still drain under existing limits; no claim of immediate interruption. No new endpoints, scanning targets, port limits, VPN routing/native behavior, storage schema or TV/Lite changes. Exact-head CI and hardware acceptance pending; published 2.1.9 unchanged.

### Diagnostic projection cost

#248 merged `61c28d572396d0fc426ecc5286881dd0cb05a25c` after exact-head checks 46603707220 and 46603707286 passed; merge tree matches. Next slice reduces repeated calculations without changing ranking or security semantics: Health.rank uses a single pass over the existing window, does not build timeline dots or sort latency samples when a positive current ping is available, uses primitive latency storage otherwise, and preserves the exact historical median, formula and persisted 16-character SHA-256 prefix. Shield observes DNS inspection keys only while an inspection result exists, uses reactive connection invalidation plus the existing ten-second system refresh interval, and reads installer metadata once per Shield projection. Three additional JVM regression cases authored: rank parity across windows, persisted hash compatibility and conditional DNS observation. No new endpoints, polling frequency increase, schema, native, VPN/routing, TV/Lite or release changes. Exact-head CI, actual resource measurements and device acceptance pending; signed 2.1.9 unchanged.

## 2.1.10 integrated release gate

See [candidate scope and acceptance](releases/v2.1.10.md). 23 new regressions across #245–249; verified 672 passed / 5 skipped / 0 failures/errors at #249 head before version bump. Require #249 and integrated candidate gates before merge. Physical Rust, resource and device acceptance remain open. No signed release yet.

## Privacy Shield action center — approved redesign

Signed 2.1.10 published on 2026-12-01 at `1cd91c54b77a9dd3bb606ab746a974d9208c6492`, release CI 46619513150 PASS, author-signed APK SHA-256 `aeea85560ad6ad37e2098e299cacdb56d89526c0b8dd7a8517cb7bd0f097e4ba`, size 22713232 bytes. Physical Rust and performance acceptance remain open. Next change is one integrated Shield redesign: plain-language status and prioritized recommendations on overview, score and technical details expandable; five grouped check categories, fixed header/tabs, explicit existing actions and battery settings link. DNS settings observations do not imply leak protection, unknown is never success, external direct-IP comparison retains separate consent. Existing probe targets and settings/routing remain unchanged. Timeline records completed network/ports, family HTTP, direct-IP comparison, DNS config and VPN visibility observations, compares only matching categories and retains last 12 sanitized entries in process memory; no disk migration, raw addresses, server identities or logs. RU/EN dictionary updated and five regression cases authored. CI and actual device UI acceptance pending. Current signed APK is unchanged.

## 2.1.11 release gate

Shield action center integrated via #251. See [verified integration and candidate acceptance](releases/v2.1.11.md). Require candidate CI, actual showcase inspection, exact merged source and author-signed testing APK before device acceptance. Process-only history and existing privacy boundaries retained.

## Shield follow-up

2.1.11 signed and published; physical acceptance remains open. Align overview and DNS warning projection and reject partial configuration as completed evidence. See HANDOFF; verify exact-head CI before merge.

## Shield diagnostic ownership

Shield network diagnostics now carry the captured connection owner through the existing port scan, direct-IP fallback, VPN-IP fallback and chained family probes. A direct-IP confirmation applies only to the session captured when the dialog opened; changed session, frozen/demo or switching state prevents obsolete work. Existing consent and targets unchanged. Cancellation is cooperative; already-started socket operations may drain. Four regression cases authored; local red/green execution not available. Exact-head CI and device acceptance pending.

## Shield auxiliary evidence

After #253 and #254 merged with identical tested trees, verified #254 JUnit artifact 15481787083 (SHA-256 2f91ee56eee716feef69750bc1794b5afed326dc581be55f5dce9f9df17a069f): 688 tests, 683 passed, 5 skipped, no failures/errors; all 35 Shield tests passed. Follow-up binds existing port ownership and root comparison observations to the exact source scan/trace using weak references, rejects stale scan and connection generation, and checks current ownership before each existing root read. No new root capability, command, network target, persistence or routing change. Four regression cases authored; local red/green execution not available; exact-head CI and device acceptance pending.

## Shield history clear boundary

After #255 merged with identical tested tree (`e60a9dbb4e1336b2e3df7d6be5cb1d9b1ff78eee`), verified JUnit artifact 15484855105: 692 tests, 687 passed, five skipped, no failures/errors; all 39 Shield tests passed. Follow-up makes history clear invalidate all earlier history writers, including chained IPv4/IPv6 results, without canceling the diagnostics themselves or discarding live results. The existing 12-result process-only limit is unchanged. Three regression cases authored; local red/green execution not available; exact-head CI and device acceptance pending.

## 2.1.12 release gate

See [integration scope and acceptance](releases/v2.1.12.md). Require #256 complete CI and integrated candidate gates before merge; verify official author-signed APK and physical upgrade. No stable promotion.

## Main Vitrum privilege removal

Maintainer requested complete removal of privileged features from main Vitrum after signed 2.1.12 publication. Remove RootShell, BgRoot, PortOwners, VpnTruth, their settings/actions and ICMP elevation fallback. Keep ordinary app ping and reachability fallback, local port inventory, Android VPN visibility and system battery settings links. Old `rootOn` is not read, is deleted on normal preference save and remains excluded from backup import/export. Previously changed OS settings or external root-manager grants are not automatically reverted. Preserve package, signature, user data, VPN/routing, native runtime and TV/Lite. Remove obsolete tests only, retain nonprivileged regressions and add legacy backup/search coverage, source policy guard and updated showcase positive/negative checks. Source changes prepared; exact-head CI and device acceptance pending.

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

## V1–V6 integration checkpoint (2026-12-07)

V1–V6 are integrated in main through `6bf72e394c0ad56d07c202e2cf4261a1b3ec38b9`. The V6 source tree matches tested PR #268 head `662b68260a6aa120135f5a50a995ef1d4a9fe916`. [PR checks](https://github.com/lolokeksu09/Vitrum/actions/runs/47892035453) and [Android 13 startup smoke](https://github.com/lolokeksu09/Vitrum/actions/runs/47892035464) passed. Downloaded JVM XML archive 16092655896 SHA-256 `9599b320a6184f24ea450d8b6a11ff738ca3127f9a68eabb8b7ef49e58873b38` verified: 723 tests, 718 passed, five skipped, no failures or errors. Six TrafficPresentationTest cases passed. The release preparation revision requires its own CI and signed build.

Next gate: [2.1.14 testing candidate](releases/v2.1.14.md), exact-head CI, maintainer-approved signed pre-release and device acceptance. Broader modernization stages remain in progress.

## V13–V22 functional follow-up — proposed scope after V1–V12

Main app only. V13 improves the existing Smart Connect evidence freshness and permission ownership; V14 gaming quality, V15 catalog statistics, V16 subscription usability, V17 Shield explanations, V18 measured performance, V19 UI/UX, V20 remaining MVVM ownership, V21 Rust device qualification, V22 release acceptance. Each later slice requires confirmed scope and source inspection; do not infer completion. V13 candidate retains existing score weights, favorite pool, probe limits, data formats and manual connect. Exact-head tests and physical acceptance pending.

## Vitrum 2.2 visual modernization — approved V23–V24 (2026-12-09)

Baseline signed 2.1.16, main `2ba82537a5f0665207b82adb4f04e0a148b6b4bb`. V23 shared premium geometry and surfaces; V24 orbital dashboard and actual traffic charts, one coherent PR. Proposed subsequent stages: V25 server geography with honest unknowns, V26 Smart Gaming 2.0, V27 Shield 2.0, V28 visual routing, V29 analytics, V30 motion/haptics, V31 visual and resource acceptance, V32 signed 2.2.0 candidate. Do not silently geolocate or introduce new data sharing. No Lite/TV work. Keep Kotlin/MVVM/Rust, certificate, networking and stored data; physical acceptance still open.
