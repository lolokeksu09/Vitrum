# Main-app MVVM migration

Stage 4, slice 1. No new database or user data migration. Main Android app only.

## Ownership
- ConnLog and VpnEventHistory own bounded in-memory source snapshots exposed as read-only StateFlow. ConnEntry is immutable; grouped records and totals derive from the same source snapshot. Reader results from obsolete sessions or before clear are discarded.
- JournalRepository defines the read/action boundary. LegacyJournalRepository is the one compatibility adapter to AppState, existing routing rules, VPN reload and process-local history.
- JournalViewModel owns page, route filter, grouping and derived JournalUiState, combines source flows and stops upstream collection when there are no UI subscribers. Compose uses collectAsStateWithLifecycle and delegates mutation events to the ViewModel. Clipboard and transient confirmation/dialog presentation remain UI responsibilities. Report still uses only redacted events.
- RootViewModel owns the main tab and server sheet across Activity recreation. Activity retains platform permission requests, navigation rendering and service intents. No host/IP/key is saved in SavedStateHandle.

Keep current user data, route policy, JNI ABI and screen appearance. Root navigation is retained through configuration changes, not process death. AppState remains authoritative for unmigrated features; do not introduce a second persistent store. This is the first vertical slice, not completion of the whole app MVVM migration.

## Gates
Five JVM tests cover coherent projection, immutable snapshots, stale reader guard, fake repository/ViewModel state and event delegation, and independent root navigation state. Existing ConnLog/VpnEventPolicy tests remain. Physical rotation/lifecycle acceptance and visual parity checks remain required. AndroidX Lifecycle 2.8.7 explicitly declared for ViewModel and lifecycle collection; no unrelated dependency upgrade.

Next slices: server catalog and subscription use cases, home connection state/evidence, routing/settings, shield and diagnostics; retire AppState by feature only when behavior parity is demonstrated.

Official guidance: https://developer.android.com/topic/architecture/recommendations and https://developer.android.com/topic/libraries/architecture/viewmodel.

## Slice 2 — Server catalog

ServerCatalogRepository is the single UI adapter for legacy server/subscription operations, persisted sort, favorites, ping and validated connectivity. ServerCatalogViewModel owns transient filters; CatalogProjection derives favorites/manual/subscription groups, counts, rows and status from one immutable snapshot. The Compose catalog uses lifecycle-aware collection; the network callback is unregistered when there are no active collectors. Server selection continues through the established shared ServerChoiceUi policy and Android service intent rather than changing VPN semantics. The legacy filter fields are used only to seed demo/initial presentation; no new persistent data. No secrets saved into ViewModel saved state.

Functional fixes: subscriptions that have never returned a server are still manageable; offline lists remain visible, network actions are guarded, stale row actions resolve the current entity by id, rank is evaluated once per matching server. Five new projection regression tests. Physical lifecycle, visual parity and real panel acceptance remain to be verified. Health stats are still computed from the existing Health store; structured concurrency/storage migration and other screens remain open.

## Slice 3 — Home and connection presentation

HomeRepository exposes existing service state, speed/traffic statistics, game status, selected server and manual HTTP evidence as a single source. HomeViewModel combines StateFlow snapshots, a lifecycle-subscribed timer and manual probe progress; the Activity retains VPN permission, foreground service commands and other platform effects. HomePowerAction centralizes action choice, and QuickSelection/QuickStart check selection, connection state and evidence generation before applying a result. The original favorite-first pool and Pinger ranking remain unchanged. The IP request uses the existing Unix-socket connector; stale results after switch/stop/restart are rejected and repeated taps do not start parallel requests. No new automatic network requests or DNS/routing changes.

Five policy regression tests cover power state, stale selection and queued starts, IP session identity and timer/evidence expiry. Existing Pinger batch remains blocking/callback-based; cancellation suppresses delivery, not the underlying measurement. Activity recreation, permission handling and real traffic acceptance remain open. No Rust candidate activation.

## Slice 4 — Routing profiles and rules

RoutingRepository bridges the existing AppState/profile functions and RouteExplain, preserving the existing rule order, routing options, reload behavior and stored format. RoutingViewModel owns the asynchronous rule editor and validation cancellation, while Compose holds presentation-only dialogs and app picker. Rules use a target containing profile and original object identity, so a stale confirmation or delayed GeoTags validation cannot write to a different profile or replacement rule. Bank app confirmation retains the exact mode and app list; destructive confirmations retain the original profile. Four new JVM policy regression tests. No changes to ConfigBuilder, DNS, TUN or actual route decisions. Legacy geodata/ASN download actions remain in their existing adapters; full settings migration and physical acceptance are still open.

## Slice 5 — Settings and automation

SettingsRepository/SettingsViewModel expose a typed, lifecycle-observed settings snapshot. Protection, connection, automation, network/DNS, appearance and scalar service preferences use typed actions, input validation, frozen-state checks and save-before-effect dispatch. Unchanged values no longer trigger repeated scheduler updates. Scenario edits modify the latest record; network assignments update only the requested field and check current server IDs; stale Wi-Fi rule edits cannot recreate a removed rule. Existing keys, WorkManager names, VPN reload vs next-connect behavior and route config are preserved. Hysteria slider uses a transient draft committed at the end of the drag to avoid repeated encryption. System permissions, backup/wipe, speed/diagnostics and the service result UI remain existing adapters. Five JVM tests verify mutation gate and assignment preservation; real device automation and settings UI acceptance remain open. No schema migration.

## Slice 6 — Shield, diagnostics, game and measurement controls

DiagnosticViewModel owns coroutine jobs for service diagnostics, single-server speed and app traffic queries. Results of a speed measurement cannot be published for a different session; app traffic requests use a latest-request generation. Bulk speed confirmation captures the candidate list and revalidates the same IDs and links before execution, keeping the confirmed traffic bound. Direct IP diagnostics now require an explicit confirmation, not only a generic ports/IP button. ShieldViewModel owns lifecycle-aware snapshots, DNS inspection and explicit actions; system permission flows and existing privacy/score semantics are preserved; privileged flows were subsequently removed. GameViewModel owns game preference actions and read-only state. Existing underlying Pinger/Shield workers remain callback/thread based; cancellation of a coroutine does not guarantee immediate cancellation of blocking socket/OS reads. Three new policy tests. Physical VPN, game network and diagnostics acceptance remain open. No schema or config builder changes.

## Catalog IO owner

CatalogActions is the process-scoped command boundary for catalog UI writes. CatalogActionQueue runs accepted operations in FIFO order on a bounded single IO worker, rejects overflow visibly and does not cancel accepted edits on ViewModel destruction. URL move approval is matched against the current pending offer before execution. Sort/favorites use SettingsMutation rollback; shared catalog commits retain existing preference keys and lock order. Existing network refresh workers, service selection, and other AppState mutations are unchanged. This moves the scoped calls off the UI thread, not all legacy lock contention or all disk IO. No WorkManager schedule or persistent queue changes.

## Idle selection owner

IdleServerSelection is shared by manual selection, quick-connect and idle network automation. It revalidates the target ID/link and rejects protected/busy/frozen state under AppState monitor; SettingsMutation rolls back a rejected submission. QuickStart and permission requests carry the link in memory, never saved state or logs. Home kill-switch and scenario override edit together. RayVpnService still owns active switch/failover publication; no changes to its lifecycle or routing. The AppState monitor does not globally serialize service transitions; physical VPN checks remain required.

## Routing profile transactions

RoutingProfileCatalog stages transitions independently of AppState and preserves existing rule references. Profile edits and scoped routing repository edits use SettingsMutation rollback; rule editors distinguish stale targets from rejected persistence. Scenarios request profile reload only on accepted activation. The app-selection draft flow is unchanged; SharedPreferences.apply remains asynchronous and full concurrent/disk/physical VPN acceptance is not established.

## App routing picker draft

RoutingViewModel owns an in-memory RoutingAppsDraft and the explicit apply/cancel contract. Checkbox edits do not mutate AppState. The repository checks the original mode and list under the existing monitor, uses SettingsMutation for rollback and returns a typed result. The picker remains open on failure; a stale draft must be cancelled and reopened. App discovery runs on Dispatchers.IO; AppPickerContent renders immutable inputs with callbacks. No package list is added to saved state or logs. Existing persisted data and active VPN behavior are unchanged. Physical picker/rotation and next-connect acceptance are pending.

The game dialog uses the same draft with a distinct entry marker, preventing duplicate picker rendering. Game mode may prepare a selection while app mode is All; no change to the routing mode itself. Fixed the old AppPicker call detected by compileCloneKotlin in run 46446905766. New checks required.

## Scenario and schedule guards

Scenario template uses SettingsMutation as a compound edit. A rejected profile or idle policy selection aborts the scenario VPN action. Connectivity callback scheduling has one main-handler owner, and service destruction rejects stale callbacks. Schedule execution checks current settings and cancellation immediately before dispatch under AppState monitor; WorkManager timing remains inexact. This is not a guarantee of cancellation after an Android service intent has been delivered. Device lifecycle, network transition and scheduling acceptance remain open.

## Diagnostic feature decomposition

DiagnosticRepository/DiagnosticViewModel, ShieldRepository/ShieldViewModel and GameRepository/GameViewModel now have distinct files; existing factory and interfaces remain. Game settings and shield recommendations use SettingsMutation, preserving live values on rejected submission. Game discovery reports only newly added unique packages; target changes clear measurements only after accepted save. ProbeSession includes selected link in memory to reject speed results for a replacement link. Existing shield scoring and VPN routing semantics are unchanged. Existing blocking workers and full device acceptance remain follow-up.

## Home render state

HomeTab retains one lifecycle-aware HomeUiState collector. Structural derived state isolates HomeChrome, elapsed seconds, HomeTraffic and HomeEvidence; dynamic child composables read their own projection instead of invalidating the outer tab on every tick. Evidence identity and expiry continue to use existing EvidencePolicy. No second clock or repository subscription; actual recomposition counts and device UI parity still need measurement.

## Catalog row reuse

Catalog projections reuse structurally equal rows from the immediately preceding active upstream subscription; replacement links, measurement changes and removed servers are never retained in the next projection. There is no separate long-lived link cache or stability annotation. Probe progress is collected inside CatalogProbeNotice and row comparison is collected inside composed menu content. Lazy content types distinguish row and subscription layouts. Actual Compose skipping and large catalog profiling remain pending.

## Retained startup maintenance

RootViewModel retains non-sensitive maintenance submission state across Activity configuration recreation. Startup subscription checks and WorkManager scheduling are submitted once per retained owner, not once per rotation; settings-triggered scheduling remains separate. This does not guarantee completion of asynchronous WorkManager operations. Critical AppState restoration remains synchronous. Bundled missing assets use streamed atomic publication; existing files are not changed. Actual launch timing and device rotation acceptance remain pending.
