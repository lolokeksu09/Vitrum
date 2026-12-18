# V91 — targeted UI and accessibility review (candidate)

## Observed evidence

Separate PR trees, debug Android 13 x86_64 synthetic showcase, not a signed build or physical TalkBack verification. Downloaded archives, independently checked SHA-256 and ZIP CRC (PASS):

- V85 UI [artifact 17168271578](https://github.com/lolokeksu09/Vitrum/actions/runs/50156563877/artifacts/17168271578), SHA-256 `90a35b8f6941fd0572e9eb5f9d939e6eb7a4767dd557fe3c8fa2d474754827fa`: visually inspected four actual captures `help-shield-copy-{en,ru}` and `protection-shield-copy-{en,ru}` and their XML; new wording visible in both languages and light/dark examples.
- V86 UI [artifact 17168689716](https://github.com/lolokeksu09/Vitrum/actions/runs/50157827037/artifacts/17168689716), SHA-256 `29d1e74bcccff14d83dd3bfacde23e660e08e8e2b032e5806336789a19004273`: visually inspected `catalog-review-protected` and `catalog-review-ready`; Apply visually disabled/enabled respectively. Existing exact-head showcase CI PASS on both branches. The screenshot is not an actual provider update or a physical VPN check.

## Defect and correction

V85 XML `settings-network.xml` exposes two identical `What is this?` descriptions for DNS and Traffic help; `routing-filters-expanded.xml` exposes three identical descriptions for different groups. `network-200.xml` shows the generic Russian label. This makes the actions ambiguous for screen-reader navigation. Name each shared GroupTitle and RoutingAdvancedSection help icon using the existing localized Help label and section name. Preserve icon size, visual content, touch target and click behavior. No new strings or networking changes. The existing screenshot harness gains EN DNS/Traffic distinct-label checks, a real DNS help open/dismiss, routing Filters help open/dismiss, and RU DNS help at 200% font. Current implementation is source reviewed; exact-head emulator tests and new screenshots pending. Full TalkBack, contrast, all screens, physical UI and integrated V85–V91 audit NOT RUN. No version bump or signed build.
