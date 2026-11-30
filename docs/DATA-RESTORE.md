# R5 — backup restore transaction boundary

The existing encrypted v1/v2 backup envelopes, AES-GCM/PBKDF2 parameters, preference keys, root exclusion and legacy normalization are unchanged. No database or preference migration is included.

Backup.restore still holds the AppState lock and checks that VPN is idle. BackupRestoreTransaction.prepare stages all sensitive fields through Vault.sealFields with one Keystore lookup. A malformed field, encryption exception or incomplete encrypted map prevents replacement. The previous stored snapshot is captured before replacement. The transaction freezes saves before commit; a failed commit or ordinary exception attempts to reinstall the previous snapshot. Only confirmed rollback unfreezes. Successful restore and unconfirmed rollback remain frozen until restart.

The pure tests cover typed data, encryption failure, successful replacement, commit failure and rollback exception. They simulate storage results and are not proof of actual disk durability, power-loss recovery, Android Keystore availability or process-death behavior. The physical upgrade and backup/restore acceptance gate remains open. Global AppState save failure can still leave modified memory; a safe general mutation transaction is separate work.

## Scoped settings submission rollback

The SettingsRepository mutation boundary uses a reversible edit journal under the existing AppState monitor. Rejected/throwing snapshot submission restores the touched fields in reverse order; unchanged edits do not submit or schedule effects, and demo edits are memory-only. Active profile encoding stages a snapshot without replacing its object identity before submission. This is not a disk transaction: SharedPreferences.apply remains asynchronous, other AppState writers and AutoStore/catalog commits are not made atomic, and direct scenario templates/legacy mutations are not covered. No schema migration. Actual device Keystore and concurrent lifecycle acceptance remain pending.
