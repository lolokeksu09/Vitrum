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
