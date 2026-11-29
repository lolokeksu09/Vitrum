# Secure persistence and backup migration

Stage 2 of the main-app roadmap. Backup envelope/payload v2 includes decrypted auto-server plans and network-server policy inside the password-encrypted AES-GCM container. Old v1 backups remain readable, but cannot recover JSON auto-server plans which were never exported; those entries and stale selection are removed, and the subscription can be refreshed. Old device-bound network policies can only be recovered if the original Keystore key still works. Do not restore v2 with older Vitrum versions.

AutoStore now reads an encrypted authoritative autoPlans preference, falling back to the existing encrypted autosub.dat only when the preference is absent. The old file is not deleted. A successful restore commits preferences and auto plans together, freezes further persistence, then requires a process restart. Backup import is refused during active/protected VPN. Export refuses files exceeding the existing import limit. Previous keys are not changed.

AppState pre-encrypts all protected fields before editing preferences; a failed encryption or locked field prevents the whole save. Subscription mutations and result application share a short state monitor; network I/O stays outside it. Generation invalidation prevents a deleted, moved or mode-toggled subscription from accepting an obsolete response. HTTP connections are disconnected on exit.

Limits: normal AutoStore changes and AppState.save are still separate preference commits; a complete transactional repository migration and failure-injection acceptance remain open. No schema/database migration or VPN routing changes. Real Keystore transfer and process-death tests require a device. Rollback to older APKs is not supported after writing new authoritative auto plans.
