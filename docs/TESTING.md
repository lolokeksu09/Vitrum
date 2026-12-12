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

### V13 Smart Connect evidence candidate

Four additional regression cases exercise changed endpoint, exact monotonic expiry, auto-plan history isolation and permission callback ownership; existing plan identity test extended. Device acceptance: large catalog, changed probe endpoint, JSON plan refresh and strategy change during measurement or permission, denied/repeated permission, manual connection. No claim of atomic service-level start or network performance improvement.

### V14 Smart Gaming candidate

Five new JVM regression cases cover failed setup, failed recovery without invented attempts, measured recovery, ranking parity and complete-series history eligibility. Physical acceptance: test a reachable target, unreachable target, interrupted tunnel, cancellation, and compare rows and recommendation; HTTP measurements are not UDP game packet loss. CI pending.

### V15 server comparison candidate

Four regression cases cover day/week boundaries, future/invalid samples, method separation, P90 minimum count and failed samples, stale selection IDs, deduplicated reads and cancellation. Device acceptance: compare four servers, change the window, remove or refresh a selected server, use an auto plan, verify no additional network probes and check RU/EN and large-font dialog. No physical or performance claim before testing.

### V16 subscription refresh journal candidate

Five regression cases cover typed privacy-safe errors, fallback and partial JSON outcome, stale owner rejection, cancellation and retention limits. Device acceptance: queue multiple subscriptions, retry one, exercise fallback, DNS/TLS/timeout/unsupported and JSON failures, delete or move a pending subscription, cancel periodic work, and verify history clears after process restart. No physical acceptance claimed.

### V17 Privacy Shield candidate

Four regression cases cover stale/future/wrong-server clock data, IPv6/DoH evidence limits, warning priority and separation of unknowns, and evidence source labels. Device acceptance: expand all recommendations, navigate to unknown items, switch VPN session, verify expired clock evidence is not reused, compare Russian/English and large text. Direct IP comparison still requires separate consent. No leak-resistance or physical acceptance claim.

### V18 performance candidate

Five regression cases cover projection identity/invalidation, event-only updates, bounded journal cadence, unchanged idle speed list and resumed traffic, and date-range totals across year boundaries. Device performance acceptance remains open: compare 2.1.15 and the integrated candidate on the same physical ARM64 device, identical server/profile and OS power mode, with journal disabled/enabled, idle VPN and controlled foreground traffic. Record process CPU time, PSS, journal display delay and battery/energy observations over repeated equal-duration runs; distinguish app from Xray process. Do not compare charging/thermal states or claim energy savings from JVM assertions. Check that the existing VPN watchdog, fail-closed behavior and accounting remain unchanged.

### V19 main dashboard design candidate

One new adaptive traffic layout case and expanded navigation threshold tests. Visual acceptance remains open: review light/dark, Russian/English, 320/393/680dp widths, landscape, font scale 1.0/1.5/2.0, idle/connected/connecting/blocked/error states, long server names, traffic graphs and all four tab destinations. Check actual TalkBack order and screenshots, not only layout policy assertions. No visual or physical-device claim before inspection.

### V20 backup MVVM candidate

Five regression cases exercise picker admission and duplicate results, cancellation, wrong-password retry, explicit confirmation, active VPN refusal, dismissed confirmation, format failure and disallowed entry. Device acceptance: cancel each picker, rotate during picker and unlock, test an invalid or oversized document, verify wrong-password retry, confirm restore with VPN running and stopped, then verify restart prompt and read back a self-created backup on a disposable test profile. Do not restore or erase real user data during automated verification. Exact-head tests and physical acceptance pending.

### V21 Rust qualification candidate

New tests: one Linux process ownership regression, one opt-in ARM64 synthetic FD lifecycle regression (six rounds), two mocked Python snapshot identity regressions. CI runs host/parser tests and compiles the device kit, but does not execute physical instrumentation. Use SOURCE_COMMIT and SHA256SUMS to identify the exact tested artifacts. Retain the C rollback and existing pending promotion record. Physical 4/16 KiB, real TUN, reconnect, failover, kill switch, network transition, cleanup and resource comparison are not established by these checks.

### V23–V24 premium dashboard candidate

Two JVM policy cases cover status precedence and orbital sizing. Screenshot and interaction acceptance pending: all seven service states, no-server and no-selection actions, short landscape, 320/393/680dp widths, font scale 1.0/1.5/2.0, light/dark, Russian/English, TalkBack and reduced system animation scale. Tap the single orbital control to verify existing start/stop/add/choose behavior. Compare filled traffic charts against actual sample values; no visual acceptance inferred from compilation. Physical VPN acceptance and energy measurements remain independent.

### V25 offline server geography candidate

Four authored JVM tests cover aggregation, missing/invalid coordinates, deterministic bounded clustering, filtered catalog independence and single-country selection. Verify no-flag-only, many countries, missing atlas code, offline, refresh while open, existing filter combinations, 320/393/680dp widths, large fonts and TalkBack. Confirm a map tap only filters; use existing server row controls to connect. Physical geolocation is not tested or inferred. Rendered review and exact-head CI pending.

### V26 Smart Gaming 2.0 candidate

Four authored JVM cases cover copied and absent series, actual response counts, common chart scale and bounded comparison. UI acceptance: disconnected/mode off, live with empty/single/failed/mixed samples, large font and narrow layout, in-progress/partial/complete/expired results, target draft changed, comparison toggle and reset on new batch. Confirm selecting a row uses the old guarded action and comparison never changes the connection. Verify common chart scale and no interpolated response across failed requests. HTTP measurements are not UDP game latency or packet loss. CI and screenshots pending.

### V27 Privacy Shield 2.0 candidate

Four authored JVM cases cover all five result states, category severity and unknown DNS, same-kind history filtering with clock changes, and unchanged observations. Visual/device checks pending: empty and populated history, five filters, zero-count categories, large text, light/dark, TalkBack, category navigation and unchanged existing consent. Verify copying and clearing still apply to the complete history. The count ring is not an estimate of protection or leak freedom.

### V28 visual routing candidate

Four authored JVM cases cover saved counts, disabled rules and separate exceptions, default actions including unknown, excluded applications and unknown verdicts. Verify shortcuts, editable/read-only profiles, rule order and scroll target, no rules, all app modes, large font, dark/light, preview invalidation when input changes, and unchanged confirmation on existing mutations. CI, screenshots and physical interaction pending.

### V29 traffic analytics candidate

Four authored JVM cases cover coherent copied daily records, absent vs recorded zero, date boundaries and exclusion of future days, chart scale, and selection fallback. Visual/device checks pending: empty history, one day, mixed RX/TX, month start/end, horizontal scroll and TalkBack, 320/393/680dp widths, large fonts, light/dark, midnight refresh, clear confirmation and unchanged traffic limit. No claim of device accuracy or energy improvement without device evidence.

### V30 shared microinteractions candidate

Three authored JVM tests cover finite motion constants, explicit still behavior and changed-destination feedback. Visual/device checks pending: press/cancel/release, rapid taps, navigation reselection, reduced animator scale, switch/segment semantics, dark/light and large fonts. Confirm that no feedback implies successful VPN connection, no action duplicates, and interactive bounds do not shrink. Benchmark resource use rather than inferring gains from draw-phase state reads.

### V31 integrated visual qualification

Seven individual PRs #288–#294 passed 14 CI workflows. Combined exact-head CI remains a new gate. Existing Android 13 debug-emulator showcase is expanded to capture connecting, switching, blocked and error states and to tap the real atlas header and assert the expanded explanatory label. All existing exact-label assertions remain unchanged. Review generated PNGs for content clipping, visual hierarchy, chart readability, contrast, and navigation; synthetic screenshots are not physical VPN acceptance. V31 does not establish ARM64, reduced-motion behavior on hardware, or CPU/RAM/battery improvements. Run physical acceptance before stable promotion.

### V32 release candidate

V31 downloaded XML and screenshot archive verified (808 tests, 803 passed, five skipped; 27 images). Contact sheet review found overlap at font scale 2.0 in Shield's ring. Move total count and label outside the ring at font scale >= 1.3; verify normal and 200% screenshot after the change. Final release CI and physical acceptance pending.

## V33–V34 — complete Home dashboard slice (candidate)

The 2.2.0 visual audit found the disconnected hero occupying 1149 of the 1928 visible content pixels in the archived navigation hierarchy (Android 13 synthetic debug, default density). The redesigned Home removes the redundant status capsule/off subtitle, reduces decorative orbital diameter to 156/112dp, keeps a single accessible 48dp-minimum action, and renders a clear primary action. Shared page/panel/spacing tokens and callback-only Home components standardize header, selected server and tools. Traffic stays ahead of detailed HTTP evidence; Gaming, journal, Smart Connect/My IP, Kill Switch, Privacy Shield, add/QR paths and server navigation remain reachable. The action label comes from the same existing power policy used at click time, including conflicting status flags; no service start/stop rules, storage, signature or VPN behavior changed.

Acceptance: existing status/power policy regressions plus new action-label cases, layout/token cases, all seven connection modes and unselected/empty fixtures; Android 13 screenshot profiles for 320/360/411/600dp, RU/EN, dark/light, 130% and existing 200%; actual server, add/cancel, unselected-server choice, Gaming and Shield entry/return assertions. Synthetic fixtures never connect. Exact-head Android compilation, CI, screenshot inspection, TalkBack, rotation and physical ARM64 testing are pending. Do not equate authored coverage with a passing run.

Initial V33–V34 qualification: PR head `620d29f8eef14e5421f6a1b9db0495de36e3dd97`, synthetic merge `a28b004edf55461e22a5543972a228e8e29a9d1a`, identical source tree. CI 48430624971 / 48430624925 / 48430624916 passed. Downloaded JVM archive 16346207976 verified (813 tests, 808 passed, 5 skipped, no failures/errors); showcase archive 16349120014 verified (36 screenshots, 28 navigation assertions, no nonempty crash logs). Visual review found the English synthetic error fixture's subtitle remained Russian. Added its missing dictionary entry and direct translation plus emulator assertions; exact corrected-head CI and screenshot review pending. This is a demo-localization defect, not evidence that production VPN errors are all untranslated. Physical acceptance remains pending.

## V35 — server catalog and offline atlas (candidate)

Complete catalog presentation slice: compact map launcher, fullscreen map and lazy accessible country list, stable cluster membership across density/catalog changes, real offline Natural Earth 1:110m land geometry (public domain, source and transformation in docs/licenses/natural-earth-land.txt), adaptive cells with 48dp target budget where width allows. No administrative boundaries or server geolocation. Flags in labels remain the only country source, and last latency is historical minimum, not a new test. Compact server rows prioritize distinct latency/unknown/measuring/failure states and preserve descriptions, stability, favorite, selection, comparison, subscription management and import actions. Filtered count comes from existing disjoint row projection; reset retains existing sort behavior. No networking, permissions, storage, signature or VPN changes.

Acceptance: added pure adaptive-clustering, stable-membership, latency-kind and filtered-count regressions; real emulator assertions for map entry, multi-country cluster expansion, country filtering, dismiss-without-change, clear, back, empty/filter recovery, offline, busy and synthetic measurement states; large-font map capture. The map uses the same coordinate projection as CountryAtlas and remains offline. All Android builds, screenshot review, large-text/TalkBack and physical acceptance remain pending for this exact revision. Existing checks retained.

V35 initial qualification: Android 13 startup 48500738326 and showcase 48500738285 passed. PR checks 48500738412 failed at translation coverage: `NEW: CatalogQualityPolicy.kt|Нет ответа`, `REMOVE FROM BASELINE: ServersScreen.kt|Нет ответа`. The label was relocated; runtime capitalization already translated it, but the exact-entry coverage check rightly rejected the relocated omission. Added an explicit dictionary entry and removed only the now-resolved baseline line. No CI rule weakened. Corrected revision still needs CI and screenshot review.

## V36 — Smart Gaming dashboard (candidate)

One complete presentation slice: fixed Smart Gaming header, test admission and progress at top, target editor opened on demand, explicit validation and discard, recommendation action next to its evidence, immediately visible result cards and comparison, live HTTP metrics and game routing controls. Preserve repository/Pinger ownership, click-time recommendation identity/freshness, result order, probe cancellation, existing selection guard, 12-sample limits, app selection and settings persistence. A test remains an HTTP measurement, not game UDP latency. Missing/failed/one-response series never invent average or jitter; unknown loss is shown as unknown. Synthetic fixtures contain explicit in-memory raw samples and localized catalog names, never create a recommendation or contact a network. New pure policy tests cover all 16 admission combinations, recommendation identity/eligibility and incomplete/invalid metric data. Showcase exercises results, compare including the shared-scale panel, target editor, partial/busy/empty/live and 200% font; bounded scroll is derived from a visible app scrollable accessibility node, not screen coordinates; actual CI, rendered screenshot review, TalkBack, rotation and physical acceptance pending.

## V37 — Privacy Shield and traffic analytics (candidate)

One dashboard/evidence slice. Shield: compact status-count bar and text filters instead of the large ring, primary check and limitations before distribution, recommendations before category navigation, expandable unchecked details, stale-filter recovery, bounded adaptive dialog. All evidence, DNS UNKNOWN semantics, consent for direct IP, score caps, actions, checks and diagnostic history unchanged. Traffic: single period-based dashboard including Today, chart before detailed breakdown, Today uses a single summary without duplicating the day or plotting one redundant bar, no fabricated zero summary when there are no records, recorded zero distinguished from missing data, localized units, separate monthly limit with current usage and existing app traffic permissions/clear confirmation. Calendar accounting, notifications, persistence and network behavior unchanged. Explicit debug-only immutable traffic fixtures do not touch TrafficLog. Regression cases for stale Shield filters, today/empty/zero traffic; emulator scenarios cover period selection, empty state, cancel reset, Shield navigation/history, existing 200% captures. Android compilation, CI, rendered review, accessibility/rotation and physical acceptance pending.

## V38 — settings information architecture (candidate)

Typed catalog owns 12 destinations (11 preserved IDs plus data), headings, descriptions and grouping. Ranked bilingual search preserves the query and hub scroll on return; data shortcut returns to Protection. Adaptive width and IME padding. Backup, restore and destructive reset moved intact to a dedicated page. Custom update source and schema disclosed separately. Corrected automatic Shield text against MainActivity calling Shield.runNet() with compareDirectIp=false. No changes to networking, settings mutation, persistence, signing or version. Added route and search tests and synthetic emulator search/open/back, empty/reset, erase cancellation and expanded update scenarios. No destructive operation executed. Exact-head CI and visual review pending.

V38 source review: search now uses language-independent dictionary translation (`I18n.translate`), not the active-language-only `I18n.tr`, so English titles and descriptions remain searchable in Russian UI. Explicit current update-source label stays visible when advanced details are collapsed. Data reset retains its original confirmation, now with a distinct error-colored outlined entry. Added shortcut-return and collapsed-details assertions; exact-head execution pending.

## V39 — root navigation and lifecycle (candidate)

One RootViewModel owns tab, legacy server-sheet visibility, typed settings page, query and nested Protection→Data origin. A single pure reducer handles back priority (modal sheet via its existing dismiss callback, nested data, page, search, root), ignores settings events from inactive tabs/covered states and preserves settings state across tab switches. Settings composable receives state/callbacks; only presentation scroll/focus remains local. Revision-based scroll reset avoids jumping to top when merely re-entering a tab. Existing stable tab indices and destination IDs retained. Activity Bundle stores only tab, page ID and nesting flag; no queries, credentials, dialog state or URLs are written by this navigation snapshot; invalid route values normalize safely. Existing lock, VPN admission, permissions, dialogs and business logic unchanged. Existing startup tasks inside Root LaunchedEffect now run once per retained Activity owner rather than on rotation/re-entry; process restart may run them again. Five pure reducer tests cover back order, retained tabs, stale callbacks, valid/invalid restore and idempotent queries. Emulator script exercises tab switching, retained data page and search, rotation and nested back; no VPN or destructive action. Actual Android execution, recreation evidence and screenshot review pending. V38 unsigned packaging failure had no underlying exception in log; retry of failed job requested separately, no gate weakened.

V39 source review: repeated destination events now leave the existing state unchanged; arbitrary late events from a nested page are rejected, except for the intended Protection→Data transition. Added regression assertions and real landscape/portrait captures whose PNG dimensions must confirm the rotation. Exact-head execution remains pending.

## V40 — combined qualification and release preparation

V39 head `2a1dc9e8a5289c211f132045a78208a1632ab42d`: PRs #296–#302 have 20 successful latest workflow results. Showcase synthetic merge `f108c9670873a534719a0981239466f873005abf` matches tree `4917ce9043f3cbc456a325bb71a8bead6ff02341`. Verified archive 16388728345 (`9d5b80b794e145b9c395f37049fcbc747ade513e09006cd0702aa7d8d7beed5a`): 158 JUnit XML reports, 830 tests, 825 passed, 5 skipped, 0 failures/errors. Verified showcase 16389984884 (`74e6813716b1b5e564f8c76d7d1509a3906489c02bcef26947967af6e19e2193`): 65 PNGs, 95 navigation PASS assertions, no nonempty crash logs, actual landscape 2280x1080 and portrait 1080x2280. Six contact sheets reviewed. Verified startup archive 16391284898 (`3a8e1c11bd5ada86cce84daca2b5b2c799ceb22221671d5e60a1d5adccbd6761`): debug and emulator release launch/relaunch PASS; not author-signed ARM64 acceptance. V38 packageRelease failed once without inner cause and passed one retry. These are predecessor results, not evidence for the changed integrated V40 tree.

Visual review found selected server failure text inheriting the green selection color and light atlas system icons with poor contrast. Corrected severity priority, neutral missing/pending text, shared error tokens with contrast assertions on selected surfaces, and existing EdgeToEdgeDialog setup in atlas. Added a light failure-state capture. All existing checks preserved, including engineering PR #296's XML validator and broader showcase trigger. Final tree must pass combined CI and actual screenshots before merge; no physical acceptance or new APK yet.

## About page — compact identity and progressive disclosure (candidate)

User observed the 2.2.1 About screen exposing a long certificate, component list, service endpoints and development notes. Default view now shows existing Vitrum logo, actual installed version, copyright, no-ads/analytics statement, problem report, confirmed GitHub link, and three compact legal/privacy/signature disclosures. Only one disclosure expands at a time; the state contains an identifier, not report or URL data. Certificate mismatch/unavailable state remains visible; fingerprint, installer and copy action remain available. Full bundled license texts, component sources, existing attribution and service descriptions retained; the obsolete automatic Shield wording is corrected without network changes. AI development note no longer rendered on About; existing attribution source kept. Report generation/redaction and user-initiated sharing retained, with explanatory text in the report dialog. New CI scenarios verify collapsed technical text, report and source cancellation, full license text, fingerprint, services and large font Russian. No report sent, URL opened, data reset or actual network probe in these tests. Android CI and actual visual review pending. No version, signing or runtime changes.

## Help page — compact categorized glossary (candidate)

The 16 existing definitions and their order are preserved exactly in HelpCatalog/GLOSSARY. Four collapsed groups replace the wall of text; one category and one topic may be open, with accessible expanded/collapsed state and 48dp minimum targets. Search uses the existing case-insensitive all-word matcher with Russian/English title and body translations, ranked titles and explicit empty/reset. Arbitrary search text is not persisted to a Bundle. Tests cover IDs, group coverage, bilingual search and toggle behavior; emulator assertions cover collapsed/expanded, actual typing/search/reset and Russian 200% font. No changes to network, signing, storage or version. Stacked on About PR #305 exact head, whose 3 CI runs passed. Exact-head tests and visual evidence pending.

## Network and DNS — progressive disclosure (candidate)

Existing DNS preset/custom address validation, current DNS IPs, DoH and traffic choice remain prominent. Existing advanced DNS, TLS fragmentation/fingerprint, MTU and latency controls are grouped in independently expandable sections showing current settings. Existing callbacks, descriptions, validation and apply/reload timing preserved; no VPN, DNS, transport, probing, security, persistence or version changes. MTU editor draft is retained outside the disclosure. Disclosure state consists only of known UI section IDs. Added focused disclosure-policy tests and emulator scenarios for collapsed fields, DNS/MTU/latency expansion and Russian 200% font; no live settings mutations or network tests are performed by new scenarios. Exact-head tests and visual review pending.

Source review: removed duplicate DNS divider, normalized indentation of advanced disclosure blocks, and added emulator expansion assertions for both TLS sections. All 20 original settings mutation calls preserved in the same multiplicities. Tests and actual frames pending.

## Connection settings — compact startup, background and schedule controls (candidate)

Existing startup toggles, background battery optimization status and settings launch, subscription auto-update, monitor/Wi-Fi and history count/confirmed clear are preserved. Manufacturer instructions are on demand; battery warning and action remain visible. Enabled schedules display exact days/hours/minutes and reveal their existing numeric editor on demand; minimum 15 minutes, 5/4 digit filtering and immediate update effects are unchanged. Existing lifecycle ON_RESUME refresh retained. Unit tests cover exact formatting and input limits. Emulator checks collapsed instructions, actual expansion, auto-update and monitoring toggle/editor (debug Demo mutations skip persistence and scheduler effects), history-clear cancellation and Russian 200% font. No history deletion or real scheduled work in new scenarios. Exact-head tests and visual acceptance pending.

## Routing advanced — compact presentation (candidate)

Only the Advanced tab layout changes. Existing editable-profile guards remain, Russia mode and mobile whitelist switches stay directly accessible. Filters, existing service presets, database controls and strategy selectors are grouped behind independent disclosure rows with current summaries; help remains independently accessible and database busy/failure state remains visible when collapsed. All original routing mutation and refresh/delete invocations preserved, with unchanged callbacks and confirmation paths. Rules and Apps tabs untouched. Existing next-connection notice retained. New synthetic emulator scenarios exercise only section navigation/expansion, no switches, network requests, or deletion. Added English labels and 200% Russian coverage. Actual CI and rendered review pending; no VPN behavior or data-format change.

## Automation settings — compact schedule, scenarios and server assignments (candidate)

Keep three original master switches and all existing help and callbacks. Schedule shows exact configured time window and equal-time warning before expansion; original time draft and parser retained. Enabled network scenarios use independent disclosure rows, with trusted Wi-Fi permission and template behavior preserved. Network assignments and per-Wi-Fi rules remain inspectable even when auto-selection is disabled; original edit guards retained. Both permission launchers remain outside their disclosure content. Only local presentation identifiers are saved. New emulator cases exercise collapsed/expanded assignments, empty Wi-Fi rules, debug-only schedule and scenarios toggles, and Russian 200% font; no permission requests, templates, server selection or real scheduled VPN work in added tests. Original repository skips scheduling/service effects in Demo.active. Source action inventory and argument lines checked; CI and rendered review pending. No runtime, storage, version or signature changes.

## Routing Rules — compact summary and primary rule editing (candidate)

Routing flow uses the unchanged saved-setting summary and defaults to collapsed. Compact view shows apps selection, enabled/disabled rule counts, fallback and additional exceptions; full diagram and existing navigation targets remain on expansion. Route prediction remains available without expansion and is explicitly not measured traffic. Existing bypass warning remains visible above the summary. Add rule appears before the list, long instructions move into existing help, empty editable and read-only profiles have a concise state. Existing ordering, rule actions, profile guards, conflict warnings and default-action confirmations retained; Apps/Advanced unchanged. Added Android 13 cases for disclosure, editor/preview cancellation and Russian 200% font. No routing action saved by these cases. Source inventory verified; actual build, CI and screenshots pending. No runtime, signature or version changes.

## Routing Apps — icon-backed full-window pickers (candidate)

Routing mode and tools separated. Existing shared picker (also used by Gaming) and route prediction use full-window, safe-inset/IME-aware lists with actual PackageManager application icons, visible-row async rendering, bounded 96-image dialog-local cache and initial fallback. No new permissions or network access. Search by label/package preserved; package IDs optional, automatically shown for ambiguous labels and package-only matches. Selected-only filter does not mutate draft, count includes hidden saved entries; Done/Cancel and stale-save guard unchanged. Route preview loads asynchronously, shows full lazy list rather than first 80, then original destination/port/protocol form and evidence limits. Same prediction call and bank confirmation retained. Tests cover filtering/identity disclosure; emulator cases cover Demo mode toggle, selected filter, package search, cancellation and app preview selection. Actual CI and rendered review pending; no device verification or release claimed.

Local focused Kotlin harness: 12 assertions PASS against exact RoutingAppListPolicy.kt Git blob 995836519101bec9f02b97902197eaddd51ff3a1. Covers case/whitespace, package search, selected-only filter, empty/no-match and package disambiguation. This is not Android rendering or actual icon acceptance. Refined UI script to avoid assuming a pre-existing empty selection and to require the actual Vitrum label as well as package search text.

## Protection — focused security controls (candidate)

Reorganizes existing controls into connection protection, checks/log, privacy and connection stability. Kill switch and Android always-on VPN remain immediately available with an explicit limitation notice; no claim that a setting proves leak protection. Automatic Shield check retains direct-IP consent information; existing full help remains available. Privacy controls use short descriptions with existing details on demand, including the lock grace period and notification timing. Stability disclosure contains original reconnect, Hysteria2 timer and server auto-switch controls with enabled-count summary. Data shortcut unchanged. All original model call sites and system settings intent retained. New emulator cases are disclosure-only, with large-font Russian coverage; no security settings toggled, network checks or permission requests. Actual build, UI and physical acceptance pending.

## Diagnostics — task-first compact layout (candidate)

Connection checks first, speed measurement and server comparison in separate cards, journal actions together. Speed file address and log-level controls are disclosed on demand, while active operations, cancellation, results, log privacy warnings and confirmation dialogs remain visible/available. Existing diagnostics, measurement, consent and clearing callbacks/guards preserved. No new diagnostic capability, network requests, security changes or storage changes. New emulator cases only open settings disclosures and cancel log clearing; no real measurements, diagnostics, log deletion or setting changes. Updated existing 200% font check for reordered sections. Source action inventory and consent dialog identity checked. Actual Android CI and rendered review pending.

## Service — compact updates and memory settings (candidate)

Existing source selection, default GitHub auto-check guard, manual check, custom update URL editor and Xray memory values retained. Update privacy disclosure remains visible before manual check; original full explanation is accessible in section help. Custom source shows configured status rather than the URL; example file format is disclosed separately. Memory selector is collapsed by default with exact current value and reconnect notice. No update, signature, installation, network, storage or VPN behavior changes. Four original model actions and arguments checked. Added emulator cases for nested format, memory controls and Russian 200% font; no download, update check or setting mutation. Exact-head CI and screenshots pending. Compose component design guidance reviewed at pinned upstream revision.

## Data and backups — compact backup and explicit reset (candidate)

Backup actions remain available as the original adaptive action pair with existing idle guards. A short password/restore warning remains visible; included and excluded data are explicitly listed on demand. The four existing busy phases show distinct progress text; password inputs, file selection, encryption, repository and restore transaction remain unchanged. Reset has its own section and explicit irreversible-data-loss notice, with the original destructive confirmation byte-identical. No additional export format or data migration. Emulator checks default/expanded backup contents, 200% font and reset cancellation; Demo rejects actual backup operations, and no new test invokes file operations or confirms deletion. Source readback verifies unchanged actions/dialogs, not runtime acceptance. Compose state/effects skill and pinned guidance reviewed. Actual CI and visual acceptance pending.

## Appearance and Traffic — final settings presentation candidates

Appearance: effective-theme palette sample, existing theme/language selectors and separate vibration/notification controls. Existing index mapping and all four callbacks unchanged. Traffic: keep existing interactive analytics and missing-data semantics, concise accounting note with full help, exact current limit usage and on-demand limit editor; separate history reset with original confirmation. Existing app traffic results, permission actions, period controls, limits and callbacks retained. No counter, query, storage, network, version or signature changes. Demo scenarios capture dark/light/200% font, limit disclosure and existing reset cancellation; no new mutations or permission requests. Source inventory verified; actual CI and visual acceptance pending.

## V41 — catalog projection performance

Scope: avoid repeated flag decoding, subscription counts and geography construction on filter/connectivity/health-only updates. One cache per active catalog collection, released on cancellation/unsubscription. Server snapshot equality invalidates static metadata; pings/selected ID invalidate geography only. Publish complete entries after cancellation checks. History lookup, ranking, filtering, row reuse, network and persistence remain unchanged. Five focused regression tests cover filter/online parity and fresh history reads, ping/selection invalidation, renamed/removed/auto servers, cancellation and synthetic 1,000-server/21-projection work count (21,000 baseline versus 1,000 flag reads expected; not elapsed-time or device energy measurement). Exact-head CI and device CPU/PSS/energy measurements pending.

### V41 — isolate app-traffic presentation from diagnostic ranking

Traffic settings now collect an independent two-field snapshot of the existing result and busy state. A traffic-only screen no longer constructs or collects full diagnostics (including game candidate ranking and log tail). Full diagnostic state is initialized lazily on its first consumer, preserving the original state stream and all request/session/cancellation/permission behavior. Both streams stop upstream collection with no subscribers. Three coroutine regression cases cover traffic-only zero full reads/collections, independent full-state activation, and stop/reopen freshness. No actual CPU/PSS/energy claim before device measurement. The catalog component passed all three workflows at 82d33b2; new combined revision requires its own CI.

### V41 — bounded routing app icon memory

Both routing/Gaming selection and route prediction retain their existing icons, sizes, fallbacks and package inventory. Replace the count-only LRU with a 3 MiB allocation-weighted budget; minimum charge 32 KiB preserves the former 96-entry ceiling. At 144px ARGB_8888, theoretical retained pixel allocation for 96 icons falls from 7,962,624 bytes to at most 3,145,728 bytes (37 full-size entries at tightly packed size). Visible row references and temporary decodes are outside the cache budget. Dispose each dialog-local cache on close; late decodes cannot repopulate it. Never recycle a bitmap possibly held by a visible row. Three budget-policy JVM tests authored; real cache behavior via existing picker showcase, CI and physical PSS/scroll profiling pending. No new permissions, routing, network, version or persistence changes.

### V41 — remove eager full diagnostics from root startup

The always-composed root diagnostic dialog formerly initialized and collected full diagnostic state even when no report existed (including server-candidate ranking, log and result-map projection). It now collects only a validated report flow. An absent or unowned report avoids even the session/catalog lookup; existing generation invalidation, demo behavior, exact session/link ownership, result after navigation and explicit dismissal remain. Full diagnostics is initialized only by its actual screen consumer. Four focused coroutine/policy cases cover root isolation, report delivery/clear/replacement, generation invalidation and offline ownership/no-session-read. No startup scheduling, security initialization, stored data, network requests or signing changed. Existing startup smoke records launch timings; physical cold-start latency/CPU/PSS and energy effects remain unmeasured. Exact combined CI pending.

### V41 — eliminate no-op traffic accounting work

A zero-delta sample now bypasses daily-log date resolution using the same positive-byte predicate previously applied inside TrafficLog.add. Preserve the sampler, traffic speed publication, network classification, minute maintenance, storage calls, limit checks and stop flush. TrafficLog reuses one immutable JSON snapshot while the calendar date and data are unchanged; add, clear and load/import invalidate it, and date changes recompute the existing 62-day retention cutoff (including clock rollback). No schema, retention policy, notification or connection changes. Four regression cases cover idle reuse, actual mutations/import/clear, date boundary/rollback and exact delta predicate. In a synthetic 60-save unchanged same-day scenario serialization is performed once rather than 60 times; this is a source-derived work-count expectation, not a measured energy saving. SharedPreferences calls remain unchanged and no disk-write saving is claimed. Exact integrated CI and physical profiling pending.

### V42 — monotonic connection watch intervals (first slice)

Source finding: the watcher formerly measured elapsed intervals using wall time. Clock adjustments can therefore prematurely expire the existing retry-reset, probe-warmup and Hysteria restart windows, or postpone them. `ConnectionWatchTiming` uses Android elapsedRealtime for durations and retains the original strict/inclusive thresholds, reset sites and enablement/ownership gates. User-visible advisory/history dates still use wall time. No changes to TUN, DNS, endpoint selection, native process ownership, retry counts or probe destinations. Four deterministic JVM cases model forward/backward wall-clock adjustment independently of elapsed time, exact boundaries, restart reset and Hysteria enablement. Real device clock-change/suspend/network-transition behavior not run; verify on ARM64 without changing production network policy. Source finding, not a reproduced field incident. Exact V42 CI pending. V41 remains a separate parent PR.

### V42 — coalesced network handovers

Source finding: the former Boolean request could be claimed after the newly available network was lost; callbacks during Xray restart used connected=false and could lose handover requests. Pending work now belongs to the tracked network state under the existing session lock. Claim only on the latest available network with reconnect enabled, retain pending work during loss, coalesce rapid replacements, discard pending on disable or terminal session reset. Established TUN/since ownership continues across transient Xray restart, not blocked/stopped sessions. Repeated loss is idempotent; unrelated loss does not invalidate current evidence. Watch/game probe ownership rejects known loss or queued handover. Existing callback-generation guards, restart path, retry counts, routes, TUN and Kill Switch unchanged. Four JVM regression cases authored. A loss arriving after a claim can still interrupt an in-flight restart; no promise of seamless handover. Android physical Wi-Fi/mobile/offline/restart/STOP acceptance pending; source scenarios not field reproductions. Exact CI pending.

### V42 — bounded crash recovery and offline periodic-restart deferral

Source finding: the existing crash watcher counted up to three attempts for child deaths, but a failed spawn during any retry immediately called terminal fail. CrashRestart now shares the existing three-attempt budget between failed spawns and subsequent child deaths, retaining 1/2/3-second backoff, 1.5-second startup confirmation, session generation checks and original terminal fail path (including effective Kill Switch). Scope is the crash watcher only; initial START, manual switch and other relaunch contracts are unchanged. Optional Hysteria timed restarts defer on known loss/pending handover, while required local crash recovery and existing handover logic remain active. Four crash-loop regressions and one network-policy regression authored. Source inspection confirms the early terminal branch; no real fork-failure or offline field incident reproduced. Exact CI and physical process-death/offline/STOP/Kill Switch testing pending.

### V43 — resource projection reuse

Source finding: Home recomputed selection and alternative availability for each traffic or evidence emission even with an unchanged catalog. The cache is collector-local, keyed by immutable SnapshotStateList.toList identity and selected ID; direct synchronous action snapshots do not use it. Home captures one LocalDate for the daily-traffic cache key and read. TrafficLog retains a single 31-date plan and a single immutable overview per exact date/data state under its existing monitor; all positive writes, import and clear invalidate the overview, and a forward/backward date change rebuilds it. Existing month totals, week ordering, missing-versus-zero, positive-byte accounting, retention, disk-save cadence and monitor frequency remain unchanged. Six JVM cases cover 1000-server identity reuse across 60 reads, changed/deleted servers and selected ID, idle overview reuse, midnight/rollback, mutation/import/clear and active traffic parity. Work-count expectations are deterministic, not measured CPU, memory, or battery effects. Exact-head CI and physical profiling pending.

### V44 — background work ownership

Source findings: periodic subscription iteration kept traversing the remaining list after its allowed predicate became false; a later enabled setting could admit more work in that same execution. Both periodic workers now use a monotonic cooperative lifetime which retires when cancellation/disable/frozen/demo is observed; subscription iteration stops before the next item. Existing WorkManager scheduling, constraints and network operation timeouts are unchanged. Automatic whitelist and ASN entry points formerly spawned a new thread on each qualifying startup; identical pending/running requests now coalesce under one process-local reservation, released on launch/action failure and completion. Changed ASN sets are not silently dropped; the action rechecks enabled presets at entry. Manual refresh and existing publication/serialization checks remain authoritative. Six focused tests cover cancellation, re-enable, normal order, 60 duplicate submissions, changed keys, action and launch failures. No guarantee of interrupting already-blocking IO; no physical background/device or measured battery evidence. Exact-head CI pending.

### V45 — streaming health history persistence

Source finding: ordinary Health.save built a JSON object/array tree for up to 100,000 samples, then materialized a full JSON string and UTF-8 byte array before atomic persistence. HealthJsonWriter writes the same hashed-key object and three/four-field numeric sample arrays incrementally into a bounded buffered UTF-8 writer. The encoder also backs toJson for backups, where a full string remains necessary. The existing Health monitor, prune/save cadence, file path, valid key schema, ordering, method IDs, legacy import and failure handling remain. SafeFileReplace finalizes encoding while the candidate descriptor is still open, fsyncs, atomically replaces the live file and removes unsuccessful candidates. Seven JVM tests authored: exact legacy schema and restored rank, 10,000-sample file round trip, empty replacement, UTF-8 encoding, partial write recovery, invalid raw key rejection and 100,000-sample counting sink with no document-sized append. These demonstrate source-level elimination of document-sized temporary structures, not a measured heap/PSS or battery reduction. Exact-head CI and device save/restore/memory acceptance pending.

### V46 — skip redundant health history writes

Source finding: Health.save was invoked after probes and runtime cleanup even if no sample changed, causing a complete private-file write and fsync. HealthDiskSnapshot retains only metadata of the last successful atomic write in this process. Health invalidates it on add, clear, successful import and any pruning/eviction that removes samples. The original force-prune still runs before each save decision, including clock/retention changes. A missing file, different target or changed size/mtime forces a rewrite; metadata is not a content integrity check and the private file remains owned by Health. Failed attempts never acknowledge the revision, first save after process restart always writes, and dirty writes use the unchanged V45 atomic writer. Six JVM tests authored: 60 unchanged calls, actual sample mutation, exact retention boundary, clear/import, missing/replaced target, initial preexisting file and failed write retry. Work-count scenario is not a measured flash wear, latency or battery claim. SharedPreferences apply behavior and backup transaction semantics intentionally untouched because async apply is not a confirmed disk-write acknowledgement. Exact CI and physical I/O profiling pending.

### V47 — home traffic rendering isolation

Source finding: HomeTrafficPanel observed the aggregate HomeTraffic; one changed history or counter invalidated the panel scope, and SpeedCol Canvas allocated paths, brush and stroke during draw. The panel now passes the existing authoritative State to direction-specific derived history states and individual derived readings/totals; graph cache reads its own history in drawWithCache and uses the same dimensions, baseline, path, fill, colors and stroke. No extra collection, timer, fake stability annotation or source of truth. Cache lifetime belongs to the graph composition. Five geometry tests authored: empty/single samples, legacy coordinates, negative/zero baseline, Long extremes/zero size and 40-point resizing. These are geometry tests, not evidence of actual Compose skipping or frame timing. Exact-head Android screenshots (normal and adaptive/font scale), JVM CI and measured frame/recomposition profiling pending.

### V48 — avoid unnecessary startup work

HomeViewModel is constructed for root pending-connect handling even on non-home tabs. Previously its dashboard StateFlows called repository.current twice during construction. HomeStateStreams now initializes only on dashboard state access and seeds both state flows from one current snapshot, preserving while-subscribed behavior, timer semantics and independent permission/action reads. History restore retains the original bounded parse, invalid-row handling, retention and stable timestamp sort when required, but directly adopts already ordered deques and reuses a compiled key regex. Three tests authored for unused dashboard, single fresh seed/live updates and sorted/unsorted legacy history parity. No change to synchronous security initialization, assets, startup maintenance, VPN or persisted schemas. Actual cold-start time, main-thread trace and physical device profiling NOT RUN; exact CI pending.

### V49 — QR import lifetime and resource stability

Source finding: the raw Thread in the image-picker callback captured MainActivity and could publish after another QR or external input, without explicit bitmap release. RootViewModel now owns a replaceable coroutine request. Only the newest non-cancelled request can publish on the owner scope, camera/external input retires previous image work, and owner clear cancels work. Blocking ContentResolver/ZXing decoding runs on one IO lane; cancellation does not guarantee immediate termination of a blocking provider read. The decoder uses application ContentResolver, closes both streams, validates bounds and decoded dimensions, releases Bitmap in finally before ZXing decoding and resets the reader. Existing confirmation path remains; frozen/locked state suppresses image results. Four coroutine tests authored: late obsolete result, external invalidation, recoverable failure and owner cancellation. Source evidence, not reproduced device fault. Real picker, rotation, lock, malformed/large image and device resource measurements NOT RUN; exact CI pending.

### Visual regression triage — showcase comparison

The existing Android 13 showcase captures and assertions remain unchanged. After a successful capture, the same job selects a non-expired successful showcase artifact from the latest 50 runs whose head belongs to this repository and is an ancestor of the PR base (manual run: checked-out source); it excludes the current run. Unmerged experimental PRs cannot become the baseline. The downloaded ZIP is digest-verified and only uniquely named bounded PNG entries are read. Missing eligible baseline is explicitly NO_BASELINE, not visual PASS; fetch, digest, decode or report errors fail the comparison step. Existing screenshot evidence still uploads.

The separate vitrum-visual-review artifact contains index.html, report.json, summary.md and full-resolution before/after/red-overlay PNGs for every changed, new, missing or resized scenario. The summary prioritizes changed screens; it never drops tiny differences or masks status bars. Exact changed-pixel ratio and strong change ratio (any RGB channel delta >=16) are triage metrics, not automatic UX verdicts. Dynamic time, fixtures, and Android chrome can cause expected differences. Open index.html locally after extracting the archive, inspect all changed scenarios and independently spot-check unchanged screens. Missing/new/resized screens require explicit review. Human or AI visual review still requires consuming the artifact; this job does not invoke an AI or certify contrast, clipping, accessibility or hardware. Synthetic self-test runs before comparison; no extra emulator job, app-code change, screenshot assertion removal or release change.

### Visual QA 2.0 — verified capture profiles and triage

The first comparison of 146 images had 117 differences restricted to the top 100 physical rows and 29 with additional differences, including scroll offsets and a normal-font prior diagnostics-200 image. The isolated demo composition reports applied font scale, configuration density and logical dimensions after composition; capture refuses a frame when requested font or explicit density does not match after bounded polling. Each PNG receives capture-context.tsv evidence including bounded scroll count; later replacement of an existing named PNG replaces its context for comparison. Slower accessibility-derived swipe gestures reduce fling variability; exact anchor positions are not guaranteed. The observer only runs in debuggable synthetic Demo mode. Existing navigation, launch, rotation and crash checks retained.

Every pixel and changed PNG pair remains in the visual report. Prioritize missing/new/resized, profile/scroll-count mismatch, content changes, and portrait 1080x2280 top-band candidates (bbox within first 100 rows). The latter is geometric triage, not a proven status-bar exclusion. Legacy baseline without metadata is UNKNOWN. No masks or auto-acceptance; clock, subscription/connection durations, system chrome and debug fingerprints remain variable. Actual CI/profile validation, screenshot review and runtime overhead measurement pending. No new emulator job, release or signing change.

### Visual QA 3.0 — complete review queue and contact sheets

The existing visual comparison artifact additionally contains review-sheets/index.html, JPEG sheets with up to six before/after/diff triplets per page, and review-queue.json. All non-unchanged scenarios are indexed exactly once, ordered by triage class then strong-pixel ratio and scenario name. Each entry has a report-local VQA ID, NEEDS_REVIEW status, suggested check, context, changed-pixel statistics, bounding box, and links to the original full-resolution evidence. No automatic defect verdict, source edit or hidden pixel exclusion. Missing/new/resized frames show unavailable panels explicitly. Identical runs produce an empty queue, not a visual certification. The same Pillow self-test covers complete inventory, missing panels, links, zero candidates and pagination before the existing emulator boot. No extra emulator job or dependency. Exact CI and full-size artifact review pending.

### Visual QA correction — observed profile failure

PR #329 passed all three workflows. PR #330 showcase run 48796221191 failed before comparison, at settings-diagnostics-200: expected Compose font 2.0, observed 1.0. The guard correctly refused the screenshot. The adjacent 1.0 → 2.0 reset between two 200% scenarios is an avoidable competing configuration update; exact Android propagation ordering is not yet proven. Keep 200% across them, scope log evidence to the current app PID and allow at most one explicit reapplication/relaunch of an initial synthetic scene when profile evidence is missing or mismatched. App crash, launch failure and post-navigation capture failures are never retried. All published PNGs still require matching Compose evidence. PROFILE_RETRY is logged; a second mismatch fails the run. Exact corrected CI must rerun the original scenario and existing font/rotation/navigation matrix. No assertion weakened.

### Visual QA 4.0 — evidence-bound correction loop

A visual queue item is a candidate until a reviewer inspects full-resolution evidence. Record a confirmed defect, cause and expected observable correction; fix the relevant code on the authorized PR and rerun the existing showcase. Each new report and queue includes exact checked-out Git source SHA, run ID and attempt. Every screenshot row includes original decoded RGB SHA-256, including unchanged images. After inspecting the corrected full-resolution frame and relevant assertions, write an explicit decision file (schema below). The closure tool binds the decision to both report file SHA-256 hashes, distinct source/run identities, the same scenario, both reviewed frame hashes, and the expected corrected capture profile; missing evidence and unresolved decisions are rejected. It never asserts a pixel difference is a defect or that an unchanged screenshot proves a fix. It does not authenticate GitHub evidence: first verify the downloaded artifacts against GitHub metadata and CI results. A reviewer must independently inspect all relevant frames and tests; no autonomous source changes, deployment, merge or stable promotion.

Decision schema (values must be taken from actual reports, not invented):
- original_run, corrected_run: exact current_run objects from both report.json files.
- original_report_sha256, corrected_report_sha256: SHA-256 of exact report.json bytes.
- reviewer: identity of actual human or agent that performed the review.
- fixes: non-empty array of objects with screen (full PNG scenario name), original_status CONFIRMED_DEFECT, corrected_status VERIFIED_FIXED, defect, cause, fix, verification (specific evidence), original_rgb_sha256 and corrected_rgb_sha256 (respective after_rgb_sha256 values), expected_corrected_profile (complete intended after_profile object).

Command: `python3 tools/showcase-review-closure.py --original BEFORE/report.json --corrected AFTER/report.json --decisions decisions.json --out receipt.json`. Paths refer to extracted verified artifacts and a reviewer-authored file. Output is a validated review receipt, not a visual verdict. Synthetic self-test runs before the existing emulator boot. Old reports lack run/frame identities; do not manufacture them. A rejected or missing original capture must be recorded as a capture failure in CI rather than falsely closed as a visual defect with two rendered frames.

### Visual QA retry crash guard — review correction

Corrected CI 48806050856 passed, including 146 verified profiles and 280 navigation assertions. Latest Codex review identified a remaining failure path: a crash during profile waiting could be treated as a retryable mismatch and cleared by the next launch. Capture now records the initial process PID and checks process identity and crash evidence before waiting, after waiting regardless of result, after capture, and before allowing the retry. Attempt-specific launch/crash logs are retained, and a dead or changed process fails rather than relaunching. Exact corrected CI and review pending. This change protects retry diagnostics; it does not prove every possible crash timing is detectable.

### Performance QA 1.0 — startup and process memory

After the existing Android 13 debug and throwaway-signed R8 release smoke checks, collect five force-stopped process launches per variant in the same isolated x86_64 emulator; verify COLD/ok and positive ActivityManager TotalTime, a single live unchanged process, no fatal crash and positive main-process TOTAL PSS three seconds after launch. Do not clear app data or OS caches between samples, start a VPN or add a new emulator job. This is post-smoke process-cold startup, not cold boot, fully drawn time, peak PSS or author-signed ARM64 acceptance. Raw samples, median/min/max, APK SHA-256, exact Git tree/source and Actions run/attempt, runner and emulator profile are recorded. Invalid or incomplete evidence fails the measurement; performance deltas are advisory.

Compare debug and R8 release separately with the newest eligible nonexpired successful artifact from the latest 50 runs whose head is an ancestor of the PR base (manual: checked-out source), excluding current run and verifying ZIP digest, report identity and integrated tree. Compare only identical complete environment/protocol metadata; otherwise NO_BASELINE or INCOMPARABLE/INCOMPLETE_ENVIRONMENT. Flag a candidate regression/improvement only for a median delta of both at least 20% and 100ms startup or 10MiB PSS. These are engineering triage thresholds, not proven device performance; shared-runner noise remains. Existing crash/startup checks preserved. Standard-library parser/comparison self-tests run before emulator boot. The job timeout ceiling increases 40→45 minutes for ten samples. First successful integrated run establishes baseline; no speedup is claimed. CPU utilization, frame timing, battery, physical ARM64 and active VPN measurements remain separate pending work.

### Performance QA 2.0 — verified UI workload and frame/CPU samples

Use the existing showcase's final synthetic disconnected Home → Servers → Routes → Settings → Back-to-Home route. Repeat the same four transitions three times, with the original accessibility-derived targets, labels, two-second waits and crash/process checks; preserve original first-pass XML names and all existing screenshots. No new emulator, app code, network or signing change. Before each repetition reset Android gfxinfo; collect recent framestats and main-process CPU counter snapshots. The proc stat read uses run-as on the existing debuggable app, never root or elevated permissions. CPU aggregate share is process user+system tick delta divided by total guest CPU tick delta across all cores including idle. If counters are permission-denied, mark unavailable or process-ticks-only; never manufacture a percent. Process start identity, monotonic interval and counters are validated.

Parse the Android frame header by name (Flags, IntendedVsync, FrameCompleted, FrameDeadline); retain raw data and explicitly count excluded flagged/incomplete rows. Nearest-rank p50/p95, max and completion-deadline miss ratio are rendering proxies, not presented FPS or certified jank. Fewer than ten valid frames in a repetition means insufficient evidence. Medians require all three valid samples. Recent gfxinfo buffer is bounded, not all rendered frames. Exact source/tree, run/attempt, debug APK digest, emulator/host profile, workload and animation settings are recorded. Compare with digest-verified successful integrated baseline only for matching complete environment metadata. Advisory median thresholds: p50 at least 3ms and 20%, p95 at least 5ms and 20%, deadline-miss share at least 5 percentage points and 20% relative, CPU share at least 1 percentage point and 20% relative. No baseline is explicit. Raw metrics, sample-level evidence, summary and comparison are uploaded in vitrum-ui-performance-qa. Prior physical-device, signed-release, battery and active VPN measurements remain separate; no performance gain is claimed. Self-tests run before emulator boot; exact CI, coverage and overhead pending. Reference: Android Developers dumpsys https://developer.android.com/tools/dumpsys and AOSP CTS gfxinfo timing fields (Flags, IntendedVsync, FrameCompleted, FrameDeadline).

### Performance QA 3.0 — resource retention and background observation

Extend the three existing debug synthetic navigation cycles with PSS immediately before each measured route and after frame/CPU collection, outside its CPU timing interval. Compare completed-cycle PSS values to reduce initial cache-population bias. Then resolve the actual emulator HOME activity, send HOME, require its foreground identity, retain the same Vitrum process and observe five PSS/counter samples at 15-second intervals over approximately one minute after a short settle. Recheck foreground identity and process/crash evidence around every point. Resume the same app process without force-stop; assert the original disconnected Home label. No new emulator job, app-code change, real data or VPN activation.

Record before/after PSS, sampled peak (not true process peak), growth, background CPU evidence and foreground/restored PSS. A sustained nondecreasing series with at least 10 MiB and 20% growth is a candidate only. No sustained signal is not proof of no leak; caching, GC and shared pages can change PSS. Compare observed growth and background CPU with the previous matching-environment/protocol report only, using advisory thresholds. Missing CPU access remains explicit, incomplete or invalid sample/foreground/process evidence is rejected. First report without resource history states NO_RESOURCE_BASELINE. Preserve original frame/CPU metrics and their timing boundaries, with no new dependency. Standard-library self-tests cover foreground parser, growth/spike distinction, invalid PSS, missing points, PID mismatch and baseline state. Existing visual report retained; physical ARM64, prolonged soak, screen-off, active VPN and battery/power remain unverified. Timeout ceiling 45→47 minutes. Actual CI and device samples pending.

### Performance QA 4.0 — bounded integrated history and cumulative signals

Both existing emulator workflows run the shared standard-library qa-history.py after their measurements, with read-only Actions permissions. Each produces history.json, summary.md and a standalone HTML dashboard. The history includes up to eight distinct integrated trees per workload from the latest 30 successful runs, excluding expired artifacts and the current run. Verify each artifact SHA-256, exact run/attempt identity and tested tree against its integrated ancestor head; never equate a run with a published version. Older or missing artifacts can limit history. Repeated trees are deduplicated. Current workload is explicitly not a completed workflow until CI finishes; the other workload is historical evidence only. Visual counts from the current showcase must match its run/source and are candidates, never confirmed defects.

Trends are workload-specific and require identical complete environment metadata and matching resource protocol. Compare with the newest and earliest available comparable integrated points (ordered by workflow run creation, not semantic version). Apply the same advisory thresholds for latency, PSS, frame times, deadline misses, CPU and retention; flag cumulative candidates only when at least two comparable historical points exist and the earliest-to-current change crosses threshold while the nearest change does not. No aggregate quality score, no automatic merge, no claim of improvement or regression on unmatched hosts. Charts show actual comparable measurements and source/run identities. History download/validation failure fails the report rather than silently accepting unverified data. No additional emulator, runtime code or dependency. Self-test covers cumulative drift, insufficient history, same-tree exclusion, environment/workload mismatch and generated output. Exact CI and historical artifact retrieval remain pending.

### Reliability QA 1.0 — normal-app navigation and saved task

After both existing performance workloads, run a separate lifecycle acceptance on the freshly installed throwaway-signed R8 x86_64 release, not Demo (Demo deliberately bypasses saved navigation restoration). Explicitly skip onboarding without importing a server or requesting VPN permission. Navigate Settings → Protection → Data and backups using real package-scoped accessibility labels. Verify the nested page across portrait → landscape → portrait with actual screenshot dimensions and unchanged process/task. Send HOME, require resolved launcher foreground, reopen via launcher intent and assert the same task and page. Send HOME again, use ActivityManager am kill (not force-stop/clear-task) and verify old process absence, distinct new PID, same task and restored nested data page. Verify Back → Protection → Settings → empty Home. The test refuses missing labels, ambiguous activity state, unexpected task/PID changes, orientation mismatch or crashes. No production source edits or VPN activation. Restore original rotation settings and retain evidence even on failure. Screenshots, XML, task/PID, APK SHA-256, Git and run identity in vitrum-main-reliability-qa. The history/measurements occur before this workload and remain separately scoped. First-run onboarding and saved-task restoration must be confirmed by actual CI; no claim of signed ARM64, sensitive query restoration, process death under active tunnel, reboot or real data acceptance. No extra emulator; timeout ceiling 45→50 minutes. Parser and selection self-tests run before emulator boot.

### Reliability QA 2.0 — actual encrypted storage and backup round trip

In the existing startup emulator job, build the existing isolated Clone and its Android instrumentation APK in the same Gradle invocation. After normal-app lifecycle checks, refuse any existing Clone/test package, require CI, a single Android 13 x86_64 emulator and fresh empty Clone preferences. The explicitly selected BackupReliabilityDeviceTest runs three separate instrumentation processes: save synthetic theme/language/haptics/onboarding and one example.com catalog entry via AppState.trySave; restart and verify restored settings/catalog and Vault-encrypted preference; export through LegacyBackupRepository to a private cache file, verify envelope and decrypt, change synthetic data, reject wrong password, altered ciphertext and malformed restore without preference mutation, restore original backup, prove old in-memory saves are frozen; restart again and verify all expected settings/catalog, encrypted storage and no residual test backup. Password generated per test and never exported; no real user data, network call, VPN start, app-runtime change, signing change, new emulator or third-party dependency. Deliberate data replacement applies only to the fresh isolated Clone. Verify explicit one-test success and reject failure/skips per phase; artifact contains instrumentation text and exact revision/APK identities, not the backup. Actual Android Keystore/SharedPreferences/ContentResolver file URI path is exercised, not the system SAF picker, reinstall onto a different device, power-loss rollback or actual ARM64 release. Prior JVM rollback tests remain separate. Exact CI runtime pending; no claim of completed data recovery. Timeout ceiling 50→55 minutes.

### Reliability CI correction — observed failures 2026-12-11

Runs 48853010885 and 48853757149 failed Clone instrumentation compilation because Server.subId is mandatory. Supply null for the synthetic standalone fixture. Runs 48853010918 and 48853757077 exhausted Kotlin compiler heap while compiling three variants in one emulator invocation (GC overhead limit exceeded). Split Debug, R8 Release and Clone/test compilation, serialize tasks, bound the in-process Gradle/Kotlin heap to 2560 MiB for this emulator job only; do not change production build settings. This is a corrective configuration, not yet measured proof of lower memory or faster CI. Run 48852407732 completed all ten startup samples, then timed out confirming the initial resumed Activity; the older smoke screenshot shows onboarding but the failing foreground dump was not retained. Explicitly establish the initial launcher task, require unchanged PID and actual resumed task, correct the empty-Home label against HomeScreen/I18n, and preserve failing activity/window/PID/screenshot evidence. Exact foreground failure cause remains unconfirmed. Keep lifecycle, backup and JVM gates intact. Corrected runs must pass before integration.

### Reliability QA 3.0 — failure recovery and operation ownership

Extend existing JVM BackupMvvmTest and BackupReadTest, with deterministic deferred gates instead of timing-based races. Exercise provider read exception/null and retry; reject repeated actions while reading, unlocking, restoring or awaiting mandatory restart; revoke repository permission during pending read/unlock and discard completion; restore rejection and exception require a fresh import/confirmation; failed/unreadable export requires fresh password/picker; cancelled owner cannot publish a suspended read result/notice. The retired owner's state is not a reusable UI state. Validate partial-read IOException propagation and UTF-8 byte limit. These are ten added JVM tests using fake repository or bounded input stream, not real provider or emulator acceptance. The existing full Clone JVM suite and JUnit evidence gate run unchanged. No production code, scheduling, dependency, emulator or signing change. Existing Android encrypted-backup and lifecycle acceptance in preceding PRs remain separate. Exact CI pending.

### Reliability QA — confirmed ActivityRecord parser failure

Run 48857961495, artifact 16561453030 (SHA-256 fc1034e118c38b483a837e887320e10b1a6a676930b134d488f8c27a658b6298) retained the actual foreground state. Android reported topResumedActivity=ActivityRecord{e163ee0 u0 app.rayclient/.MainActivity} t22}, state=RESUMED and focused Vitrum window; the test expected whitespace directly after the component, so rejected the closing brace before the task number. Accept both observed record formats while retaining exact package/activity/task identity and ambiguity rejection. Add the exact observed line as a regression fixture. No lifecycle assertion disabled. Corrected runtime CI pending.

### V51 — update check ownership

Audit of main 1205f1e906e1 found unowned raw update threads, stale completion after source changes and stale download offers; see Updates.kt. Acceptance: one physical IO request per process, disable repeat action while busy, keep slot until existing bounded IO returns, invalidate source A→B→A even before completion, clear old offer and reset lastUpd only within accepted source edit, retire default automatic request when opt-in disabled (manual/custom behavior unchanged), reject frozen/demo starts and completions, current success advances persisted throttle only on successful save, failure releases slot, no stale dialog action. Manual retries possible after completion; no automatic retry or new scheduler. Existing HTTPS fetch, release selection, timeouts, version parsing, signer rules, browser-based installation, preference keys and VPN behavior unchanged. The UI shows existing localized Checking… while busy; generic failure does not expose a source URL or exception text. Nine deterministic JVM owner tests authored; actual Android interaction, rollback at integration boundary and CI remain to be verified. No claim of physical update installation. No dependencies or version bump.

### V52 — lazy routing rule presentation

Source audit of main 1205f1e906e1 found both editable and subscription read-only rules built eagerly in one vertically scrolling Column; the conflict audit also runs when unrelated routing tabs are visible. Rules alone now use LazyColumn with independently composed rows, fixed profile/heading/add/footer items and a saved LazyListState. Jump from routing flow to rules heading uses an item index instead of layout-coordinate feedback. Other tabs keep their existing scroll behavior. Use positional profile-qualified lazy keys (duplicates allowed, no raw rule contents in saved key) and actual Rule reference for menu state ownership; mutations retain existing exact-reference RuleTarget guards. Grouped panel appearance retained with independent segment outlines (thin seams may differ); empty state, default action, read-only status, original row order and editor actions preserved. Conflict analysis only runs in editable rules view; summary cache uses only actual inputs. Add an explicit debug-only 24-rule synthetic scene and bounded real accessibility scroll first→last→editor→cancel, with screenshot evidence. Default showcase and frame/CPU measurement workload unchanged; no VPN/config/schema/network change. One identity regression authored. Exact CI, image inspection and measured latency improvement pending; no claim that aggregate debug emulator frame times identify this bottleneck or predict physical-device performance.

### V53 — VPN command dispatch rejection

Source audit of main 20bb01634c0a found unhandled platform service-dispatch exceptions at boot, quick-settings tile, Activity permission callback and stop action, and scenario/scheduled stop; scenario start previously swallowed all exceptions. No actual device crash reproduced. Centralize those existing explicit START/STOP calls in VpnCommandDispatch. Preserve intents, service component, foreground START versus normal STOP, permission checks, existing scenario decisions/schedule, widget PendingIntent, service state and network behavior. Treat non-null component as dispatch acknowledgement only; null, SecurityException and IllegalStateException yield distinct failure outcomes and a fixed localized message; tile additionally displays a toast on rejected user action. No automatic retries or forced fallback, no new permissions, no sensitive exception text logged. Unexpected programming errors remain visible. Seven JVM tests authored for acknowledgement, null, both exception categories, exactly one call, subsequent explicit retry and unchanged command mode. Actual OS rejection, boot receiver, quick-settings tile, schedule on physical device and active VPN traffic NOT RUN; service lifecycle/foreground promotion failures and widget delivery outside this platform-call boundary. Existing CI gates retained. Skills consulted: systematic-debugging, android-architecture-data (pinned android-background-work). Exact CI pending.

### V54 — atomic network restart admission

Source trace found a check-to-retirement gap: watcher claimed pending handover (or checked the optional periodic restart) before a separate session commit and child retirement. A default-network loss callback could commit in that gap. This is a source-derived ordering defect, not a reproduced device outage. Move final eligibility/claim, existing restart state publication and existing child retirement into one session-lock admission; a loss already committed before admission defers, retains pending handover and does not reset watchers. Disabled reconnect at admission clears pending as before; timed Hysteria restart rechecks its existing conditions. The pre-existing native child stop already holds this lock; no DNS, probe, sleep or relaunch added inside it. After retirement, existing sleep, relaunch, session guards and process confirmation unchanged. Does not guarantee that network events queued but not yet processed are known or that network stays available after admission. No TUN, DNS, route, kill-switch, retry budget or automatic server-selection changes. Five deterministic JVM regressions cover observed loss then recovery, disabled reconnect, periodic deferral, retired session/closed tunnel and failed retirement. Actual Wi-Fi/mobile, network flap, loss during child relaunch and leak resistance require physical acceptance; no network improvement quantified. Stacked on exact combined V53 revision 7b2bb0ed75b5; merge only after parent and required exact combined CI/review.
