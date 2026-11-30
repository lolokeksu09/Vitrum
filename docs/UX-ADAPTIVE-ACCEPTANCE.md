# Post-2.1.4 UX — first adaptive delivery

Independent draft for patch 6, based on the last integrated main. Integration waits for patch 5. No VPN, storage, signing, TV or Lite changes. Preserve Graphite/Emerald, Manrope, logo and four destinations.

Home and catalog: use equal-width action pairs where space allows, stack below 300dp available content width or at font scale 1.3 and above. Apply to secondary Home actions, welcome/import QR actions and comparison actions. Allow catalog name and measured status to wrap at larger scales.

Acceptance pending: capture real Home and catalog screens at narrow and standard widths, light/dark, RU/EN, font scales 1.0/1.5/2.0; verify focus order, TalkBack, 48dp touch targets, QR/import, comparison, selected row, error and empty states. JVM breakpoint policy tests alone do not prove layout or accessibility. Existing startup smoke does not cover every interaction.

Second delivery: shared segmented choices adapt to per-option available width, count and font scale; selection semantics use radio buttons in both orientations, callbacks match horizontal behavior. Routing summary/rule wrapping, traffic totals and localized labels, Shield history actions and trace labels adapt. Verify all routing modes, settings choices, traffic statistics and Shield history at 1.0/1.5/2.0 font scale. No claim of WCAG or visual acceptance before device checks.

Integrated candidate 4c530ab passed PR checks 46381929440, startup 46381929451 and screenshot capture 46381929463. Manual review of the exported 17 images found broken navigation words at 200% font scale (RU and EN). Follow-up uses two rows of full labeled destinations on narrow/large-font layouts; standard navigation remains unchanged. Recheck all large-font screenshots and navigation; no signed ARM64 VPN test claimed.
