# Vitrum design specification — stage 6

Approved direction: professional network console, AMOLED/Graphite/Emerald, Manrope, original Vitrum icons and logo. Main application only. No gradients or ornamental effects in basic components; semantic state must use text and color. Opaque hierarchy, 6/10/12/16/20 dp corners, readable 48 dp targets, native ripple and stable navigation. Light and system themes retained.

## 6.1 Design system and navigation
- Four primary destinations: Home, Servers, Routes, Settings. Legacy numeric IDs 0 (Home), 1 (Settings) retained; new 2/3 for Servers/Routes. Home server shortcut opens the catalogue. Existing modal server picker remains compatible with demo paths; settings search retains routes entry. Back closes child/settings navigation first, then returns Home. SaveableStateProvider retains non-sensitive tab UI state. No VPN action or persisted config semantics changed.
- Central palette with dark graphite, emerald accent, muted text, high-contrast light equivalents. Buttons use opaque fills, no decorative gradient border; panels use surfaces instead of repeated outlines. Native filter semantics distinguish selection from assist action.
- Shared header typography, existing icons, logo and Manrope remain. Three JVM tests for palette contrast and tab/back policy; not a full accessibility audit.

## Remaining
6.2 Home and catalogue hierarchy, connection evidence, compact rows and subscription groups.
6.3 Routing profiles and explain workflow.
6.4 Shield/game/diagnostics.
6.5 Settings and accessibility/localization.
6.6 Screen capture, interaction checks, physical ARM64 acceptance and signed release.
No screenshot evidence for this revision yet. Real device layout and screen-reader acceptance remain open. No TV/Lite changes.

## 6.2 Home and server console
Home prioritizes connection state and timer, selected server, explicit HTTP evidence, traffic, then secondary actions. Two readable traffic columns stack at font scale >=1.3; values are real existing counters, not simulated graphs. Keep a wide labelled native power button rather than a purely icon-only circular target. Kill switch moves from an ambiguous header icon to a labelled switch. IPv6 text is no longer truncated inside a narrow button. Retain all original actions and route/proof wording. Server list uses compact selected rows, single overflow menu for favorite/copy/QR/delete, and collapsible subscription groups; search automatically reveals matching rows without overwriting collapse state. Favorites stay first. Import credentials are no longer saved in Activity instance state (draft is lost on recreation). Two group policy tests. No visual/device evidence yet; no VPN config changes, TV/Lite excluded.

## 6.3 Routing workspace
Three sections separate rules/profiles, apps, and advanced options. Profile selection precedes summary. Rules use numbered priority order and a single action menu; disabled rules retain readable text and are labelled; subscription rules remain visible but read-only. App-route preview clears when visible routing state changes and rejects invalid ports, with explicit prediction/measurement separation retained. Editing is dismissed on navigation away or profile mutation. Bank confirmation shows the captured app count. The existing rule order, ConfigBuilder, DNS and TUN behavior are unchanged. No runtime or visual verification yet; the preview invalidation covers visible state, not every external geodata/DNS change. No TV/Lite changes.

## 6.4 Privacy, gaming and diagnostics
Shield separates overview, network checks (HTTP evidence in its own panel, DNS policy in another), and history. Overview counts attention/unknown/OK separately and retains the qualified score. No direct IP request without consent. Game monitor labels HTTP evidence, shows unavailable jitter when fewer than two successes, stacks metrics at large font scale, and explicitly saves validated measurement targets; changing the target clears old results and busy bulk tests disallow changes. Best-server action waits for completion. Diagnostics hide completed speed results belonging to another session, handle measurement exceptions, reset old app-traffic result before a new request, and confirm log/history deletion. Two pure presentation tests. No change to route configuration or probe endpoints. Real screenshots, TalkBack and physical VPN checks remain pending; old stored malformed targets may still require correction. No TV/Lite changes.

## 6.5 Settings and accessibility
Service screen is split into service controls (root, updates, memory), traffic statistics, and diagnostics with separate settings search entries. Settings search also matches translated descriptions and normalizes Russian ё/е. Destructive server history clearing has confirmation. Shared switch details are a separate touch/semantic action; segmented controls with more than two options stack at font scale >=1.3. Chip touch targets have minimum 48dp height, button press motion removed in favor of ripple, group headers reserve space for help, usage bars expose a bounded accessibility progress value. No claim of WCAG certification. Two policy tests. Device visual, TalkBack and large-font interaction verification remain open. No TV/Lite changes.

## 6.6 Candidate acceptance
Use the existing emulator showcase workflow on the release-acceptance PR. Demo fixtures now open the actual primary Servers and Routes destinations, not legacy modal/embedded destinations. Capture twelve distinct synthetic screens, including connected/empty home, server results, diagnostics, light/dark, Russian/English and 150% font scale; exercise bottom-navigation taps via UI hierarchy. The new workflow is a gate, not evidence until the artifact is reviewed. PR #187 startup reports verified 489 passed / 5 skipped and Debug/R8 launch/relaunch; those screenshots cover onboarding only. Device accessibility and actual VPN acceptance remain unverified.
