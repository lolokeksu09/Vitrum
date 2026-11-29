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
