# Network and diagnostics resource bounds

Stage 5.1. Main Android app only.

- Update metadata is capped before allocation: custom update JSON 256 KiB; GitHub releases metadata 2 MiB. Both HTTP connections close in finally and reject redirects (including unexpected cross-origin redirects). Existing version and signature selection remains unchanged.
- Probe status lines are limited to 8,192 characters, aggregate GET response headers to 32,768; the displayed body remains bounded to 400 characters. A monotonic deadline is checked between reads. A blocking platform read may still consume its socket timeout; this is not a hard wall-clock guarantee.
- Direct IP responses read only a bounded prefix, and diagnostic/home IP parsing uses the existing validated IP parser.
- Full localhost port inventory uses at most 64 work items instead of 65,535, with the same destination, port range, timeout and worker ceiling. No measured memory or battery claim; concurrent separate diagnostic entry points remain a follow-up.
- Release manifest rejects empty/missing APKs and hash command failures. No changes to published releases.
- Eight new JVM tests and four missing/empty file cases (both creation and verification). Existing CI is the acceptance gate. Real device profiling, bounded health history, GeoData staging/rollback and other network clients remain follow-up work.
