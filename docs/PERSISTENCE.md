# Secure persistence and backup migration

Stage 2 of the main-app roadmap. Backup envelope/payload v2 includes decrypted auto-server plans and network-server policy inside the password-encrypted AES-GCM container. Old v1 backups remain readable, but cannot recover JSON auto-server plans which were never exported; those entries and stale selection are removed, and the subscription can be refreshed. Old device-bound network policies can only be recovered if the original Keystore key still works. Do not restore v2 with older Vitrum versions.

AutoStore now reads an encrypted authoritative autoPlans preference, falling back to the existing encrypted autosub.dat only when the preference is absent. The old file is not deleted. A successful restore commits preferences and auto plans together, freezes further persistence, then requires a process restart. Backup import is refused during active/protected VPN. Export refuses files exceeding the existing import limit. Previous keys are not changed.

AppState pre-encrypts all protected fields before editing preferences; a failed encryption or locked field prevents the whole save. Subscription mutations and result application share a short state monitor; network I/O stays outside it. Generation invalidation prevents a deleted, moved or mode-toggled subscription from accepting an obsolete response. HTTP connections are disconnected on exit.

Limits: normal AutoStore changes and AppState.save are still separate preference commits; a complete transactional repository migration and failure-injection acceptance remain open. No schema/database migration or VPN routing changes. Real Keystore transfer and process-death tests require a device. Rollback to older APKs is not supported after writing new authoritative auto plans.

## Combined auto-catalog commit

JSON refresh, JSON disable and subscription deletion stage a catalog snapshot and submit `servers`, `subs`, `networkServerPolicy`, `autoPlans` (encrypted together with one Keystore lookup) and `selected` in one synchronous preference editor commit. Only successful commit publishes both plan and catalog snapshots. Failure attempts restoration of the previous touched keys, including absent keys; unconfirmed rollback freezes further saves and requires restart. No preference key or format change, no network behavior change. The AppState-to-AutoStore lock order is maintained. Ordinary subscription refresh and general settings mutations remain separate; this is not global concurrency isolation or power-loss proof. Commit performs disk IO and may block the caller as the earlier AutoStore commit did. Physical Keystore, process-death and disk-failure verification are pending.

## Ordinary catalog operations

The shared staged catalog commit covers manual import/delete, ordinary subscription refresh, URL move acceptance/decline and enabling JSON. Ordinary writes do not touch autoPlans. Failed writes preserve catalog memory and suppress refresh success or follow-up downloads. Refresh deduplicates identical links, preserves current subscription metadata and loads the derived subscription routing profile only after commit; startup reconstructs that profile from subscription metadata. Synchronous preference commit can block UI callers; ordered IO ownership remains follow-up work. Other AppState writers and actual device failure acceptance remain open.

## Auto plan snapshot publication

AutoStoreState stages the next plan/owner map pair and publishes a single state reference after the encrypted catalog callback confirms persistence. Old map snapshots are not cleared on successful replacement. This does not make the nested JSON objects immutable; the existing AppState-to-AutoStore monitor order remains. Sanitizer and export copies preserve independent nested JSON objects without intermediate serialization. Storage keys, AES-GCM envelope, Keystore lookup and all-field commit checks are unchanged; no ciphertext caching. Physical Keystore and failure acceptance remain open.

## Authenticated ciphertext reuse on ordinary saves

Ordinary settings/catalog save preparation authenticates existing encrypted fields with the current Keystore key before comparing plaintext. Only exact unchanged values reuse their stored ciphertext; changed, absent or legacy plaintext values are newly encrypted. Unreadable ciphertext, wrong preference types and locked fields reject the entire preparation. No cross-operation cache; local startup/backup read sessions lazily load an existing key once, never generate a key on read. Explicit restore still uses full fresh sealing. The same preference schema, AES-GCM envelope, apply/commit and rollback semantics remain. This reduces unnecessary ciphertext changes but performs authentication on existing fields; actual CPU, disk writes, process death and Keystore failure behavior require device measurement.

## Auxiliary routing caches

ASN refresh serializes download owners separately from reader locking, stages the result and atomically replaces the existing cache file before publishing memory. Unchanged snapshots skip persistence; failed replacements leave the prior cache in memory. Automatic whitelist replacement uses the same atomic file primitive and rechecks enabled/frozen/preview state before writing. No schema or routing policy changes. Physical filesystem acceptance pending.
