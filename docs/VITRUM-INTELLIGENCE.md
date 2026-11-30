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
