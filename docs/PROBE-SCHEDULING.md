# Probe and catalog scheduling

Stage 5.3: shared exclusive probe lease for TCP/ICMP, batch HEAD, game, bulk speed, VPN HEAD and monitor. Direct TCP/ICMP now marks busy and captures mode, worker count and root permission preference at launch. Worker pool has at most one queued task per worker, preserves same-IP serialization for HEAD, and validates current server IDs/links before publishing results. VPN HEAD validates session, socket and evidence token. Game target captured before thread launch. Candidate ranking calculated once per server. Catalog projection uses Dispatchers.Default with mapLatest; the initial snapshot uses neutral scores until computed. Home uptime is cached by server, health version and minute; traffic aggregate by tick and day. Subscription worker checks enable/frozen/stopped state between refreshes; existing WorkManager names and constraints unchanged.

Four new policy/concurrency tests. Underlying native, DNS and socket calls remain blocking and not instantly cancellable. The lease serializes only these Pinger paths (other diagnostic mechanisms remain separate). Device CPU/RAM/battery profiling and production ARM64 tests remain pending. No TV/Lite changes.

## Subscription refresh ownership

Manual refresh uses one bounded download worker, separate from catalog writes. Shared leases reject duplicate id/epoch across manual and WorkManager jobs. New epochs remain admissible after mode or URL changes; old generation cannot publish under existing epoch checks. WorkManager still runs synchronous owned work with cooperative stop/disable checks before publication and fallback. Existing subLock serializes network work. No cancellation guarantee for an already-blocking socket read, no durable manual queue, no schedule change. Overflow rejects the request visibly. Three JVM lease tests; Android lifecycle/network acceptance pending.

## Cooperative probe cancellation and resource bounds

HEAD, game and bulk speed paths now consult captured target/task ownership before follow-up requests or reads; isolated readiness waits stop when target ownership is lost. Tunnel owns sockets immediately after open and closes on failed or incomplete handshake. Bounded HTTP header reader and monotonic deadline are reused for game requests. Speed reads no more than the remaining application-level body budget; headers and transport overhead are not included. Cancellation remains cooperative between blocking calls; native stop and device socket behavior still require physical acceptance. No claim of instant cancellation or measured resource savings.

DNS cancellation removes the actual queued FutureTask immediately rather than purging completion-service wrappers. Idle DNS core threads time out after 30 seconds; existing four-worker/32-queue defaults remain. Monitor passes current WorkManager stop and settings guards through the batch engine. Existing in-flight platform calls can still drain. No DNS caching, resolver policy or live VPN DNS changes.

## Catalog projection reuse

Each projection computes one history summary per unique link, including null results. Rating uses the existing aggregate formula on that summary; visible rows and comparison rows share the same row instances. Cancellation is checked between lookups so superseded mapLatest work need not finish the whole catalog. No cross-projection cache, retention change or measured performance claim. The initial neutral ranking remains unchanged.

## Traffic overview reuse

Traffic settings use one synchronized overview for day, week, month, mobile totals and seven-day rows; remember it by traffic tick and calendar day. The existing limit display reuses the same snapshot. Speed publishes both directions and session total together with one Compose mutable snapshot and keeps the existing 40-point window. Sampling and notification cadence are unchanged. This is a source-level reduction of repeated reads, not a measured recomposition or battery improvement.

## Subscription parsing and response ownership

Ordinary subscription refresh uses a line sequence and deduplicates supported links before parsing, outside the AppState monitor. The commit boundary revalidates the epoch and uses current IDs, selection and routing protection. Shared bounded reads check the monotonic deadline and cooperative ownership before and after each blocking read; existing byte caps remain. Cancellation does not return a partial parsed catalog. The primary HTTP connection closes before fallback. Full response strings and decoded JSON/Base64 still exist; platform blocking reads can still wait for socket timeout. No measured memory or latency claim.
