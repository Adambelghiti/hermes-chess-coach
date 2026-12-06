# Resource safety, readiness and operations

The existing bounded review lifecycle is retained: shared sync/async workers and
queue, queue-inclusive deadlines, per-job cancellation contexts, cached/coalesced
engine requests, bounded retention and oldest-terminal eviction. Authentication,
ownership and caller quotas apply before reading review bodies; see
[backend-security.md](backend-security.md).

## Additional hardening

- Async requests now count ingress/body-read time, like synchronous requests.
- SEE retains its exchange values but checks cancellation at entry and throughout
  recursion. Retained-offer proofs keep their separate 512-unit limit.
- If a native process remains alive after best-effort termination/reaping, its
  engine slot is **quarantined until application restart**, never reused to exceed
  the process cap. An operator alert counter and a sanitized error log identify
  this fail-closed condition. The OS can still refuse termination; there is no
  claim of instantaneous process death or automatic recovery of quarantined slots.
- Expanded game history is capped at `review.max-plies` (default 512, permitted
  1–2048), in addition to 10,000 PGN characters and 65,536 raw JSON bytes. Oversized
  history returns the existing sanitized INVALID_PGN error, not partial results.
- Chess.com has four concurrent upstream request slots, fixed host/validated
  usernames/dates, no redirects, 3s connect and 5s idle-read timeouts, a 15s body
  budget checked on reads, and a default 4 MiB response-byte cap before JSON
  allocation. A blocked read can extend the total budget by its read timeout.
  `chesscom.max-concurrent` permits 1–16 and `chesscom.max-response-bytes` permits
  1 KiB–16 MiB. Large months fail safely with 502 `UPSTREAM_RESPONSE_TOO_LARGE`
  rather than being silently truncated; connectivity failures remain 503.

Every engine process explicitly uses one thread and 16 MiB hash. The process
limit defaults to two, including readiness probes. Native NNUE memory is
additional to hash and JVM memory: size the container for both.

## Health

- `/actuator/health/liveness`: status only, independent of Stockfish. Engine
  trouble must not cause repeated application restarts by a liveness controller.
- `/actuator/health/readiness`: includes application readiness and Stockfish.
  A bounded `uci`/`uciok`, `isready`/`readyok`, `quit` startup check uses the normal
  process permits, watchdog and cleanup, with **no search**. Results, including
  failures, are cached for 30 seconds. Only one probe runs at a time; concurrent
  health callers immediately receive the cached status instead of queueing on
  native I/O. Initial concurrent status is DOWN until a successful probe completes.
- `stockfish.health.timeout-millis`: default 1000, allowed 100–5000. Permit wait
  and process execution each use this bound; cleanup can add up to two 2s waits.
- `stockfish.health.cache-millis`: default 30000, allowed 1000–600000. Health is
  demand-probed, not continuously searched in a background thread. Down status
  can therefore lag recovery by one TTL. Saturation/quarantined slots can make
  readiness DOWN. An UP handshake is not a guarantee that a deep search will finish.

Anonymous probes reveal status only, never paths or exception details. Restrict
their network exposure at the proxy as well. Aggregate health and all other
actuator URLs require OPS. Only health and metrics are exposed; env, heap dumps,
loggers, shutdown and mapping/configuration endpoints are not exposed.

## Metrics (OPS only)

Use `/actuator/metrics` and `/actuator/metrics/{name}`. JSON metrics are sufficient
for this single-instance MVP; no external monitoring infrastructure is required.

| Name | Meaning |
| --- | --- |
| `hermes.review.active` | Logical queued/running reviews, including sync |
| `hermes.review.queued` | Worker queue size |
| `hermes.review.running` | Occupied worker threads, including cleanup |
| `hermes.review.retained` | Async registry records |
| `hermes.review.duration` | Logical completion duration and COUNT, tagged by terminal `state` (SUCCEEDED, FAILED, TIMED_OUT, CANCELLED) |
| `hermes.review.rejected` | Admission rejection count, tagged by bounded error `code` |
| `hermes.http.rate.rejected` | Per-identity rate rejections |
| `hermes.http.body.rejected` | Body/reader-limit rejections, tagged by bounded `code` |
| `hermes.engine.slots.busy` | Occupied/quarantined engine permits, not a PID inventory |
| `hermes.engine.process.starts` | Native process starts, including probes |
| `hermes.engine.process.unreaped` | Fail-closed quarantines; investigate/restart instance |
| `hermes.engine.duration` | Engine lifecycle duration/count tagged by `mode` (single, multipv, targeted, probe) |
| `hermes.engine.cache.entries` | Bounded cache size, including TTL-expired entries until accessed/evicted |
| `hermes.engine.cache.access` | Hits/misses after coalescing, tagged by `outcome` |
| `coach.chesscom.failures` | Chess.com requests that failed after retries |
| `coach.chesscom.retries` | Chess.com requests retried |
| `coach.refresh.duration` | Coach refresh duration, tagged `outcome` (success, failure) |
| `coach.ai.failures` | Narrative requests that fell back after an AI failure |
| `coach.cache.requests` | Coach cache hits/misses, tagged `cache` (insights, narrative) and `result` (hit, miss) |

Timers publish count, total time and maximum. A terminal review is recorded once,
including races/repeated cancellation. Engine-duration observations include permit
acquisition for successful acquisition paths; a permit-wait timeout is represented
by the failed/timed-out review instead. Quarantined slots remain busy even if an
OS process exits later, until restart. Never tag metrics with tokens, usernames,
job IDs, FENs or PGNs. Counters and meters reset on restart.

## External protections remain mandatory

Do not expose Tomcat directly on the public Internet. An authenticating/rate-limiting
application cannot prevent unauthenticated connection/header floods. Enforce TLS,
body/header limits, absolute request/body timeouts, idle timeouts and connection
limits at the reverse proxy/load balancer. The application bounds simultaneous
body readers and bytes but cannot reliably impose a socket-level absolute timeout
while a blocking servlet body read is in progress. Whole-review deadlines include
that time **once body reading completes**. The deployment example buffers bodies
before forwarding them and limits idle body/header reads. Nginx's body timeout
is **between reads**, not an absolute upload deadline: the hosting load balancer
must impose an absolute request-body deadline (for example 15s) as well. Bypassing
the proxy loses even the idle/connection protections.

Memory, CPU and PID cgroups plus log rotation/disk quotas are hosting duties.
Jobs/results are in-memory and non-durable, and an evicted/expired ID returns 404.
One instance only: neither ownership quotas nor retention/rate counters are shared
across replicas. Use the API/deployment guide for configuration and sizing.
