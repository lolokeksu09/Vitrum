# Architecture

This document describes the repository architecture at a component level. It is not a promise that every networking behaviour is identical on all Android versions or devices.

## Modules and platforms

| Module | Implementation | Minimum Android | ABI | Role |
|---|---|---:|---|---|
| `:app` | Kotlin, Jetpack Compose, Android APIs and native Xray runtime | API 26 (Android 8.0) | `arm64-v8a` | Main Vitrum VPN client |
| `:lite` | Java and standard Android Views with a separately built native runtime | API 23 (Android 6.0) | `armeabi-v7a` | Independent reduced Lite application |

The main package ID is `app.rayclient`; Lite uses `app.rayclient.lite`. They are separate Android packages. The main Gradle module also defines an internal `clone` build type for CI and isolated testing; it is not a third public product or release.

The root Gradle project is still named `RayClient`. This is an internal project name and does not change the public Vitrum product name or Android package IDs.

## Main application

The main application is organised around these responsibilities:

- **Entry and UI:** `MainActivity` initializes app state, handles Android intents and hosts the Compose UI.
- **Application state:** `AppState` and related state holders coordinate settings, profiles, servers, subscriptions and screen state.
- **VPN lifecycle:** `RayVpnService` extends Android `VpnService`, owns the TUN lifecycle and coordinates start, stop, switching and recovery.
- **Xray configuration:** `ConfigBuilder` translates application routing and DNS settings into Xray configuration.
- **Protocol import:** `Links` parses supported share-link schemes into internal server configuration. Subscription parsing and fetching are separate paths.
- **Secret storage:** `Vault` uses Android Keystore-backed AES-GCM encryption for stored server/subscription data. If the key is unavailable or data cannot be decrypted, the application must not silently replace the existing stored data with an empty value.
- **Native runtime:** native launch support and the Xray runtime are packaged for the main ARM64 ABI. Runtime assets are retrieved and verified by `tools/FETCH_BINARIES.sh` during development/CI preparation.

These boundaries describe responsibilities, not a guarantee that every action is performed synchronously or in one process.

## High-level connection flow

```mermaid
flowchart TD
  A[User imports link or subscription] --> B[Parser and validation]
  B --> C[Application state and encrypted storage]
  C --> D[Routing and DNS settings]
  D --> E[ConfigBuilder]
  E --> F[RayVpnService]
  F --> G[Android VpnService TUN]
  F --> H[Xray runtime]
  G --> H
  H --> I[Remote proxy server]
  F --> J[Connection state and local diagnostics]
```

The diagram is conceptual. It does not specify every internal thread, socket or error transition.

## Network and security boundaries

- Android `VpnService` establishes the TUN interface. The application itself is excluded from its own VPN to avoid a recursive tunnel.
- Xray is the proxy engine. Vitrum creates its configuration from selected servers, subscriptions and routing settings; it does not replace Xray with another proxy core.
- Server credentials and subscription data must not be committed, printed in logs or included in public diagnostic reports.
- Stored secrets use the application storage mechanisms and Android Keystore. Temporary runtime configuration containing credentials must remain in the application's private storage and be cleaned up according to the existing lifecycle.
- Main Vitrum has no privileged execution or root-dependent functionality. No advertising SDK, analytics or tracking service is part of the supported architecture.
- The internal Clone build type uses a separate application suffix and is intended for testing; its signing identity is not the official release identity.

## Diagnostics are not network guarantees

A route preview explains the configured rule order. A local DNS audit explains an expected route. A request through an Xray diagnostic socket demonstrates only that diagnostic path. None of these alone proves that every application packet, DNS request or IP family traverses the VPN on every Android device.

Excluded applications, Android Private DNS, application-level DoH, user routing rules, firmware behaviour and network transitions require separate analysis and, where relevant, physical-device testing. See [TESTING.md](TESTING.md) and [docs/ANDROID_RUNTIME_CHECKS.md](ANDROID_RUNTIME_CHECKS.md).

## Build and version sources

- Main app version and package/ABI settings: `app/build.gradle.kts`.
- Lite version and package/ABI settings: `lite/build.gradle.kts`.
- Xray version declaration: `app/src/main/java/app/rayclient/Brand.kt` and `tools/FETCH_BINARIES.sh`.
- Build entry points: `tools/SETUP_ENV.sh`, `tools/FETCH_BINARIES.sh`, `tools/build.sh` and `tools/build-lite-arm32.sh`.

Terminal VPN failure now retires the owning session generation under its existing lock before shared runtime cleanup. The blocked state retains TUN ownership but not the Xray process, network callback, connection reader or monitoring workers. Worker cancellation does not interrupt the cleanup caller. Start and stop retain their existing command admission and network semantics.

For the current public release and repository state, use [HANDOFF.md](HANDOFF.md) and [release notes](releases/README.md).

### State persistence and bounded geodata index

`AppStatePersistence` owns the existing JSON codecs and snapshot preparation. `AppState` remains the compatibility facade for Compose and legacy service callers. `GeoTags` reads protobuf tag envelopes via a bounded file page buffer, caches at most four indexes, and does not treat an incomplete index as authoritative. `ShieldViewModel` owns cancellable DNS configuration inspection; IO is delegated to its repository. No storage migration or native backend switch.

### Routing request state boundary (R2 candidate)

`RoutingConfigSnapshot` captures the current Compose values in a read snapshot before local geodata/whitelist/ASN resolution. A pure mapping builds `RoutingOptions` and advisory dropped-tag information. Route preview uses the same captured app mode and application set. This does not make all independent state mutations atomic or guarantee that a request is still current when applied. `RoutingProfileDraft` centralizes editable profile capture and retains unchanged object identity without changing stored keys, rule order or stale-editor reference identity. Global AppState remains a compatibility facade; further ownership migration and runtime acceptance are pending.

### Isolated diagnostic/probe process ownership (R4 candidate)

`IsolatedProbeProcess` is the shared lifecycle of temporary Xray processes used by ServerProbeEngine and detailed Diagnostics. Each run owns a unique private directory, config, log and handle; stop is attempted before directory cleanup even if measurement fails. No live VPN descriptor is passed. The socket wait is bounded and checks process liveness. TLS diagnostics close raw and wrapped sockets on failure. Existing individual diagnostic steps, direct checks, timeouts, probe scheduling and production runtime remain unchanged, except early exit for a dead diagnostic process and log capture before cleanup. Physical ARM64 verification and durable per-method statistics remain pending.

### V7 first-run ownership candidate

`OnboardingRepository` adapts existing catalog and settings state to credential-free UI inputs. `OnboardingViewModel` owns explicit pre-connect diagnostics, rejects stale results when the selected server changes, and cancels on leaving the check page. The Activity retains platform permissions, clipboard and QR launchers; page position is saveable presentation state. The existing `ConnWizard` network checks, persistence keys, package identity and VPN start permission gate remain in place. This is not a migration of all AppState consumers.

### V9 subscription integrity candidate

Subscription refresh retains surviving catalog selection identity before matching links. Transient move confirmations are scoped to subscription and displayed URL; refresh errors and fallback admission are checked under the existing AppState monitor. Usage counters are nonnegative and saturating. Catalog persistence and encrypted schema remain unchanged.

### V10 catalog performance candidate

Health retains bounded derived catalog summaries only for existing history buckets. Writes and evictions invalidate affected hashes; clear/restore invalidate all. The original daily window and ranking rules are unchanged. Catalog projection combines country and subscription metadata in a cancellable scan. No persistent cache or schema migration.

### V11 adaptive UI candidate

The shared header, notice and message-dialog primitives retain caller-owned callbacks. Header actions move below the title under compact/large-font conditions; only explicitly dynamic notices use polite live regions. Catalog controls expose semantic state and selected row supporting text uses its container foreground. No new state owner, schema or route.

### V12 Rust runtime qualification candidate

The process registry collects confirmed exits on spawn in addition to handle polling. Live and uncertain child ownership remains unchanged. The APK verifier examines packaged Rust ELF program headers, segment bounds and alignment; it does not prove execution on 16 KiB Android. Existing JNI names, release backend selection and rollback remain unchanged.

### V13 Smart Connect evidence candidate

Freshness is measured per successful probe on elapsedRealtime, not batch completion. The existing five-minute window is reused. Smart Connect uses neutral prior plus the fresh success for JSON auto plans, whose stored link history lacks plan identity. The measured URL and context remain in memory and survive the permission gate; ordinary manual permission remains unchanged. No new network calls or persistent schema changes.

### V14 Smart Gaming candidate

The explicit series runner distinguishes failed setup from measured failures and ends an incomplete series on failed recovery. Only actual complete series enter GAME history. The same score and ordering are shared by the recommendation and displayed catalog; incomplete observations remain visible but not eligible. The active VPN live game sampler is unchanged.

### V15 server comparison candidate

The comparison dialog observes a separate lifecycle-scoped projection of selected IDs, existing repository snapshots and the chosen history window. Only up to four selected rows receive extended same-method summaries, with deduplicated reads per link and cancellation between rows. The one-minute refresh is local and exists only while subscribed. The stored Health schema, retention bounds and ranking algorithm are unchanged. Displayed seven-day history is limited to retained samples, not continuous uptime or plan-specific evidence.

### V16 subscription refresh journal candidate

SubscriptionRefreshJournal is the process-local projection of the existing serialized lease owner. A terminal outcome retires its key once; release cancels only a remaining owner. The history is capped at eight attempts per subscription and 128 completed subscription histories. Only typed failure categories, timestamps, phases and fallback flags are retained. The existing catalog repository and ViewModel expose the current subscription data and journal. Deletion, URL move and JSON-mode invalidation clear the corresponding journal. No disk migration or extra probes.

### V17 Privacy Shield presentation candidate

A single current network observation is reused for IP, ports and time. The presentation layer distinguishes settings, limited observations and unknown actual routes; prioritizes critical and protection-related warnings; and provides manual paths to existing details. Unknown IPv6 has zero weight. No change to numeric scoring formula, network endpoints, consent, routing or persisted settings.

### V18 performance candidate

The journal projection owns a bounded cache for one current immutable traffic/event snapshot, reused until the active observer stops. No additional persistent journal store. Empty EOF polling backs off from 800 to 2400 ms, while new bytes, rotation and failures reset the interval. The service still samples traffic once per second; only identical full idle chart state avoids mutation. The existing TreeMap monthly totals use its matching key range. No change to VPN routing, watchdog, accounting schema or limits.

### V19 main dashboard design candidate

The home screen uses existing Material tokens, a bounded 680dp content column and a status-accented surface, without decorative continuous animation. The Shield entry is navigation rather than an implicit protection verdict; full analysis remains in the dedicated screen. Compact traffic graphs stack and large-font server details expand. Root tab identities, selection/back behavior and existing action callbacks remain unchanged.

### V20 backup MVVM candidate

The backup vertical slice owns operation state in BackupViewModel, uses a repository with application context for crypto and I/O dispatchers, and leaves system document pickers/restart actions to MainActivity. The observable state contains phase and counts only; no document URI, password or decoded preferences. No SavedStateHandle or on-disk recovery queue. Restore uses the existing Backup.restore transaction and requires explicit confirmation. No changes to the archive format, KDF, protected keys, routing or persisted settings.

### V21 Rust qualification candidate

No changes to native runtime ownership, process ABI, Xray, TUN or routing. The qualification artifacts carry source and APK digests; synthetic tests exercise repeated lifecycle recovery and the read-only evidence tool rejects observed APK identity changes during capture. No new telemetry, permissions, device data or persisted settings.

### V23–V24 premium dashboard candidate

ConnectionHero consumes UI-only state and caller slots; a single accessible action dispatches the existing ViewModel power policy. Visual mode and status text share precedence. Ornament arcs indicate state only, not percentage or verified protection. Finite theme transitions snap when the server sheet is open; no infinite animation. Existing screen-scoped timer, traffic snapshot, networking and persistence are unchanged.

### V25 offline server geography (historical; map UI removed in V57)

The existing catalog metadata scan builds aggregate counts and last positive ping summaries. The atlas uses approximate country representative points from the pinned Google DSPL sample, not the location of servers, devices, exit nodes or auto-plan outbounds. Cell clustering is bounded to 40 cells. Unknown/missing points remain visible through the existing catalog. Country choice filters rows; it does not start or switch VPN. No new external services, dependencies or stored fields. The source and BSD license are retained with the existing geography helpers and docs. V57 removes the atlas entry, dialog and map rendering component; the existing country dropdown, filter totals and underlying metadata remain unchanged.

### V26 Smart Gaming 2.0 candidate

GameStats.row copies at most one complete-sized current series into GameRow; GameAnalysisPolicy validates sample accounting, derives batch totals and bounds current comparison to three distinct IDs. GameSeriesChart uses a shared scale for comparison, breaks on failed HTTP responses, and does not fabricate history or future requests. The existing recommendation ownership, target validation, ranking, request count, timeout, routing, game application selection and live monitoring remain unchanged. No disk history or server addresses are added.

### V27 Privacy Shield 2.0

ShieldDashboardPolicy derives count distributions and category summaries from existing presentation checks, with zero impact on weighted scoring. History filtering is read-only and uses previous same-kind records in recording order rather than wall-clock sorting. No new diagnostic requests, storage, permissions, protection assertions or automatic settings changes.

### V28 visual routing

RoutingFlowPolicy summarizes saved configuration without modifying rules or inferring route coverage. RoutingFlowPanel delegates navigation to existing tabs/editor and prediction to the existing RouteExplain evaluator. Rules retain their original indices and order. The preview graph represents the explanation stages, not observed traffic; UNKNOWN and excluded TUN stay distinct. No new sockets, requests, permissions, persistence or runtime routing changes.

### V29 traffic analytics

TrafficLog.overview copies up to 31 daily records within its existing synchronized read; missing entries remain null. The same records supply the existing weekly rows. TrafficAnalyticsPolicy derives bounded period charts locally without a new timer, collector, query, file format or permission. Calendar-month chart is through the snapshot date; the existing monthly limit retains its previous semantics. The chart represents application UID accounting while VPN runs, not operator billing or other applications' actual routes.

### V30 shared microinteractions

VitrumMotionPolicy defines bounded 90–160 ms motion and a 0.96 decorative press scale. VitrumMotionUi reads animated colors in draw and scale in graphicsLayer; the unchanged interactive wrapper owns selection, ripple and touch bounds. Navigation haptic feedback uses the existing tap adapter only when the destination changes. No infinite animation, network request, new permission or preference. Compose platform duration-scale behavior requires device acceptance.

### V31 integrated visual qualification

The integrated source retains seven stage parents. Shared Ui.kt changes, documentation and translation additions are combined by base-relative edits; duplicate new identical translations are not repeated. The orbital artwork now shares pressScale and motionScale with other controls, honors its existing still input and remembers the 48 static ring directions. No network behavior, data format or signing changes.

## V68 — VPN service ownership boundaries candidate

Extract default network callback ownership and evidence state into VpnDefaultNetworkMonitor and the generation/identity-scoped VpnNetworkRegistration. Register, retire, claim and proof invalidation share the existing VpnSessionGate lock; an unregistered listener cannot publish even in the same generation, and an obsolete generation cannot register/claim. Registration failure retires any partial listener; default-network query retains its original advisory fallback. Extract private temporary config, log, executable preparation and child launch parameters into VpnRuntimeConfig. DNS/config building remains outside the lock; private config/socket publication is generation-gated and cleanup remains in the original terminal sequence. RayVpnService keeps TUN, PID ownership, lifecycle, switch/failover, watchdog timing, Kill Switch, native process ordering, notification and public state. No changes to routing, DNS semantics, native backend, socket paths, configuration format, scheduler, permissions or storage. Service source: 862 to 778 lines (including terminal newline). Seven focused network owner tests plus existing policy/session/config tests. Exact CI and physical network handover/fail-closed acceptance pending; V68 stacked on V67.

