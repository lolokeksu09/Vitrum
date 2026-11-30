# Vitrum Intelligence — approved local feature roadmap

Scope: main app only, based on signed 2.1.8. No cloud AI, external telemetry, new endpoints or mandatory background work. Existing manual connect, routing, kill switch and failover semantics remain unchanged until a separately verified feature requires an explicit change.

| Stage | Feature | Acceptance |
|---|---|---|
| I1 | Smart Connect (this PR) | Fresh successful probe only, favorites preference unchanged, 24-hour comparable history, confidence weighting, clear selection reason, exact route and auto-plan identity, owner cancellation |
| I2 | Smart Failover | Advisory evidence and hysteresis first; explicit opt-in before automatic behavioral changes; preserve kill switch and route ownership |
| I3 | Smart Gaming | Use existing game target and measurements; separate latency, jitter and loss from general history |
| I4 | Adaptive measurement | Reuse existing worker and limits, explicit monitoring controls, bounded work, no additional default traffic |
| I5 | Local connection analysis | Explain observed failures versus unknowns, no unsupported leak/security claims |
| I6 | Recommendations and UI | Local evidence, actionable suggestions, RU/EN and accessibility, device QA |

I1 replaces the existing Home auto-pick action, not the manual power button. It probes the same favorite-or-all pool using the existing isolated HEAD engine and limits. A server must respond in the current batch. Score = 65% estimated availability + 35% fresh latency (50–500 ms normalized). Availability uses four neutral pseudo-samples (two successes, two failures), only HEAD/QUICK/MONITOR observations in the last 24 hours, full weight up to six hours then quarter weight. Gaming/unknown/future samples excluded. The current successful observation may be included. Equal scores prefer lower fresh latency then stable ID. Estimate is not a calibrated probability or VPN security guarantee. History is still keyed by link, not network or exact JSON plan; fresh result must match exact plan and strategy before commit and queued start. No new storage or network calls; existing Android permission prompt remains authoritative. Cancellation cancels only the owned probe, blocking calls can drain. Existing monitor/auto-switch ranking remains unchanged. Six JVM regression cases; exact-head CI and device tests pending.

### I2 — Smart Failover observation

Stacked on I1 exact corrected head `f5a885b62e71c1825a4a117c6829130722073e2b`. The existing active ordinary-server auto-switch watcher provides observations; no new network requests. Two consecutive timeouts or >=500 ms responses mark degraded, two consecutive responses below 500 ms mark responsive; network/socket unavailability resets streaks and is unknown, not server failure. Process/session/token changes reset the window. A 35-second freshness limit hides obsolete observations. Home displays the advisory only for current connected sessions with existing auto-switch enabled. Existing three-failure switching threshold, candidates, rollback, TUN and Kill Switch are unchanged; no predictive switching or automatic cooldown is enabled. Six regression cases, exact-head CI and device tests pending.

### I3 — Smart Gaming

I1 #238 merged `44cefacd7129eb4b4de99817e779f1b915d87450` after checks 46507146725/46507146721; I3 stacked on I2 head `953c755352710fb18dcc6fc5994dd96e8d410653`. Existing 10-server/12-HTTP-sample test only, no added traffic. A recommendation needs a finished, uncancelled batch and a complete 12-sample series with at least nine successful replies. Lower score = average latency + 2*jitter + 8*loss-percent + 0.25*(maximum-average). Ties use loss, average, ID. Batch target, strategy, connection token, exact server link/auto-plan identity and five-minute monotonic age are checked before recommending, and recommendation is revalidated on explicit click. Existing manual result selection and service switching path retained; this is not an atomic service-level measured-plan handoff or a UDP game latency test. No automatic switching, game endpoint discovery or new persisted data. Six regression cases; exact-head CI and device tests pending.
