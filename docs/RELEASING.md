# Release process

Official releases are controlled by the project maintainer. Do not publish an APK as an official Vitrum update unless its package identity and signing certificate have been verified.

## 1. Prepare the version

For Vitrum 2.1.0: install Android SDK platform `platforms;android-37.0` and Build Tools `37.0.0`. The integer SDK package name `android-37` is not published and must not be used.

For the main application:

1. Update `versionName` and monotonically increasing `versionCode` in `app/build.gradle.kts`.
2. Verify the Xray version is consistent between `Brand.kt`, `tools/FETCH_BINARIES.sh` and `tools/binaries.sha256`.
3. Update `docs/releases/vX.Y.Z.md` with the scope, compatibility, known limitations and release checks.
4. Update `CHANGELOG.md` and both README files where the current version, downloads or supported behaviour changes.
5. Check that the release notes do not claim device acceptance or leak resistance without recorded evidence.

For Lite, use `lite/build.gradle.kts` and the independent Lite documentation. Lite has its own package ID, ABI, minimum Android version and signing implications.

## 2. Validate the candidate

Run the checks relevant to the change. The main release workflow includes unit tests, Debug/Clone compilation, Clone instrumentation compilation, Xray runtime asset checksum verification and official APK signing verification.

Physical-device acceptance is a separate step. For VPN/network-sensitive changes, use the relevant manual matrix in [TESTING.md](TESTING.md) and record the tested APK hash and environment.

## 3. Sign the official main APK

The official main APK must be signed with the existing author key. GitHub Actions reads the repository secrets `VITRUM_KS_BASE64` and `VITRUM_KS_PASS`; the keystore is materialized only during the job and removed afterwards.

The expected certificate SHA-256 is:

```
8cb8b675f97239948f0b93ac4208464e856397d6141268798129c00337205c61
```

Never commit the keystore or password. Never replace the key as a shortcut. A differently signed APK is not an in-place update for users of the official build and must not be labelled as an official release.

## 4. Publish the main release

The current `.github/workflows/build.yml` supports eligible version-tag pushes, manual dispatch and explicitly opted-in automatic artifact-only candidates.

For an automatic candidate, include an updated `docs/releases/auto-candidate.json` in the maintainer-approved version PR, with the exact `tag`, integer `versionCode` and boolean `allow_pending_rust_prerelease` (true only for authorized testing with pending physical acceptance). Both version fields must increase relative to the first parent of the main merge. After `PR checks` succeeds on a push to this repository's exact current `main`, a read-only preflight validates the request and immutable source. Unchanged requests, ordinary commits, PR/fork runs, failed checks and superseded main revisions cannot initiate signing. The automatic path reuses all existing signing, source, Rust acceptance, JUnit and certificate checks and never enters the publication job. It uploads Actions artifacts only; no tag, release or stable promotion. Re-running a successful eligible main check can request another artifact-only build of that same revision. Manual dispatch remains available as recovery for a superseded candidate.

For a manual release dispatch:
- `tag` is the intended tag such as `v2.1.0`;
- for a **new tag**, provide `source_ref` as the exact branch or, preferably, immutable commit SHA to build; the workflow validates that `versionName` matches the tag before creating the release tag;
- if `source_ref` is left empty, the workflow checks out the tag supplied in `tag` and requires that tag to already exist and match the checked-out source;
- `artifact_only=true` builds the signed candidate and provenance in Actions without creating any tag or GitHub Release. It does not bypass source, new-release, certificate or Rust acceptance checks; use `allow_pending_rust_prerelease=true` only with maintainer approval for pending physical acceptance. Omit `artifact_only` (default false) for the existing publication flow, which requires separate approval.
- `stable=true` is rejected by the build workflow. All new builds are published as pre-releases. Promote a previously accepted APK by changing release metadata only, without rebuilding.

The workflow verifies that `versionName` matches the tag when a source ref is supplied, verifies the author signing certificate, uploads the author-signed APK and a separately signed debug fallback, and records SHA-256 hashes in the release notes.

After physical acceptance of the exact published APK and verification of its digest and author certificate, the maintainer may promote it using `gh release edit TAG --prerelease=false --latest`. This changes metadata only. A debug fallback is for diagnosis only and must never be presented as an official update.

All existing releases, including drafts and pre-releases, are rejected by the build workflow. The source must be an ancestor of main and the same exact SHA is passed to the publishing job; both APK digests are rechecked. A failed draft upload requires explicit maintainer recovery, never automatic asset replacement. Do not move or force-update an existing version tag. Publish a corrected build under a new patch version and explain the change.

## 5. Lite releases

The current `.github/workflows/lite.yml` builds Lite and uploads an Actions artifact; it does not create or overwrite a GitHub Release. The emulator workflow is UI-only. Do not assume that a green ARM32 build proves physical Android 6 networking.

The published `lite-v1.0.0` is a separate package and signing lineage from the main application. Any future Lite publication must explicitly state its signing identity and whether it can update the preceding Lite APK.

## 6. After publication

- Verify the tag points to the intended source commit.
- Verify the official APK's package ID, version, ABI and author certificate.
- Compare uploaded assets against the SHA-256 values in release notes.
- Verify the Release title, notes and pre-release/stable status.
- After each successful author-signed candidate build or publication, synchronize both root READMEs, [HANDOFF.md](HANDOFF.md), [CHANGELOG.md](../CHANGELOG.md), [release index](releases/README.md), version notes and any stale current-state pointers in one focused documentation PR. Record exact source SHA, run/artifact or release links, certificate and verified digests; distinguish APK SHA-256 from ZIP digest. Retain the last published/stable labels until GitHub Releases and physical gates actually justify a change. Preserve historical notes and assets; no unattended merge, publication or stable promotion.
- Do not edit release assets in place after users have downloaded them; publish a new patch release when a correction is needed.

## Release integrity

Git tags and release assets are part of the software supply chain. On 2026-11-09, the public Releases API reported `immutable=false` for the current releases. Until repository release immutability is enabled, the maintainer must treat tag protection, asset hash verification and controlled release permissions as required safeguards.

## Rust transition (2.1.7 candidate)

Default Release uses the Rust process runtime, with the original author key unchanged. Build the pinned ARM64 runtime first with `bash tools/setup-rust-android.sh` and `bash tools/build-rust-candidate.sh`. Explicit local rollback build: `./gradlew :app:assembleRelease -PvitrumReleaseBackend=c`. Never publish the rollback using the Rust release workflow or reuse an existing release tag. The official workflow rejects pending physical acceptance by default. The maintainer may explicitly authorize a signed **testing pre-release** through manual dispatch with `allow_pending_rust_prerelease=true`; a failed record remains blocked and no pending result is treated as PASS. The release remains a pre-release and includes a warning. Before stable promotion, run `python3 tools/verify-rust-promotion.py docs/releases/rust-promotion.json` without the pre-release option and verify the exact signed APK on hardware. Only actual evidence may change the record to accepted. Debug and x86_64 smoke are not native ARM64 acceptance.
