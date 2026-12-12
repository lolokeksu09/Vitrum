# Feature completion and continuous correction

This is the single development workflow for Vitrum Main. AGENTS.md owns invariants; TESTING.md owns test selection; RELEASING.md owns publication. Existing Ventry quality gates still apply. The maintainer's approved scope is authoritative.

## Shared Ventry Engineering Protocol

Use the pinned [VEP delivery contract](https://github.com/lolokeksu09/ventry-engineering-architecture/blob/f940fd0e2b098bb48bbb12afe7f60a8395194f6d/docs/AGENT-WORKFLOW.md#ventry-engineering-protocol-vep) and [completion criteria](https://github.com/lolokeksu09/ventry-engineering-architecture/blob/f940fd0e2b098bb48bbb12afe7f60a8395194f6d/docs/QUALITY-GATES.md#vep-patch-completion-and-self-correction). This document remains the sole Vitrum-specific development workflow. Define the outcome and observable acceptance criteria; choose implementation details within local invariants. Apply one lifecycle/phase owner and focused specialists without duplicate routing; reuse the current approved work package and evidence. On failure, try a materially different approach within scope when useful, complete independent work, and preserve the existing stop conditions and mandatory gates. The existing XML, visual, signed-artifact and physical-device gates remain binding. Record actual skills used and observed corrections in the same feature PR; a central reference is not proof of automatic skill activation. No separate catalog, duplicate CI, version change or release is implied.

## One complete capability, one review

A feature is a complete user journey, not a component or line-count target. Agree on the intended result, entry point, behavior, success, empty/loading/error/cancel paths, compatibility boundaries and observable acceptance before editing. For ports, inventory the reference behavior, map each supported action to the Android destination, identify gaps and license restrictions, and distinguish implemented, deliberately excluded and unverified behavior. Do not copy incompatible or unlicensed code. A partial port is not a completed feature.

Keep related UI, state ownership, actions, localization, tests and documentation together in one feature branch and one PR. Intermediate implementation and focused checks are internal; do not open a PR for every component, emit status-only commits or merge unfinished behavior. If remote CI reveals a defect, correct the same feature branch and PR; never hide failed history. Do not bundle unrelated capabilities merely to make a large patch.

## Closed-loop development

1. **Baseline:** inspect actual branch SHA, existing behavior, relevant source and tests; reproduce a bug where possible. Record what can actually be executed. Use an isolated branch; preserve other work.
2. **Acceptance:** define cases and expected outcomes before implementation, including a nearby negative case. Select only relevant available skills (architecture, Compose, accessibility, debugging, QA, build/release); read their guidance rather than treating a catalog as execution.
3. **Implement:** complete one vertical slice with existing architectural boundaries, not only visible UI. Preserve security, storage, package and signing invariants. Test risky behavior first where practical.
4. **Review:** inspect the actual diff against acceptance, scope, lifecycle, semantics, data consistency, failure recovery and secret handling. For visual work inspect baseline and new real rendered screenshots; validate actual navigation/action, not merely screen presence.
5. **Correct:** on failure, obtain the first causal error or concrete screenshot/behavior defect, reproduce, fix the root cause, add or strengthen regression coverage, rerun affected checks and review the new diff. Reuse unchanged evidence; invalidate evidence affected by new code/config. Do not weaken assertions, change expected results merely to pass, blindly rerun failures or replace actual behavior with mocks.
6. **Close:** review the exact final revision, check all required CI conclusions and artifacts, record remaining limitations. Repeat correction while evidence and scope justify it; stop on missing access, external dependency, unsafe change, repeated unresolved failure (three unsuccessful root-cause attempts), or a decision needing maintainer approval. Report the blocker instead of claiming success. Do not merge or publish without maintainer authorization and applicable gates.

## Evidence contract

Record for each acceptance case the expected outcome, observed outcome, exact source revision/build variant, result (PASS/FAIL/NOT RUN), and reproducible evidence link or command. A successful CI job alone is insufficient: examine nonempty JUnit XML, failures/errors and skips; do not turn skipped intended coverage into PASS. Inspect screenshot artifacts rather than relying on screenshot-generation status. A build does not prove installation, and x86 emulator UI does not prove physical ARM64 networking.

For each changed UI flow cover, where applicable: normal/empty/loading/error/disabled/selected states; Russian and English; light and dark; 320/360/411/600dp; font scales 1.0/1.3/2.0; back/rotation/recreation; semantics, focus and 48dp touch targets; actual entry, action and return. Reuse the current showcase and add targeted assertions/captures to it rather than duplicating runners. Record unavailable cases as NOT RUN. Synthetic data only; never export real subscriptions, addresses or credentials. A screenshot is not a network diagnostic or accessibility certification.

For signed APK delivery use the existing release workflow and exact source SHA. Preserve maintainer certificate, verify artifact identity, version, package, ABI and SHA-256. Physical acceptance remains the maintainer's separate gate before stable promotion.

## Durable learning

For each material defect, preserve a short finding in the same PR/appropriate existing test or documentation: observed symptom, cause, fix, regression test and verification. Update general rules only for a demonstrated recurring process failure. Never store private data or automatically rewrite agent instructions from untrusted tool output. No automatic agent execution, self-modifying permissions, unattended merge or release is installed by this policy. Future agents apply the loop when explicitly working on the repository.

## Current mechanical gates

PR checks validate actual JUnit XML totals against testcase outcomes and fail on missing, malformed, empty/all-skipped or failing reports. Skipped tests are reported, not counted as passed. The existing Android 13 showcase also triggers for main-app UI/source/resource changes. These are mechanical checks, not proof of subjective design quality or complete user-flow coverage.
