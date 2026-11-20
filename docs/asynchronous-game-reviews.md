# Bounded asynchronous game reviews

`POST /api/reviews/analyze` is unchanged from a client's point of view: it returns
the same `GameAnalysisResponse`, including both side statistics and existing
errors. Internally it is an MVC deferred response, so a waiting review releases
its servlet thread. The job API uses the same `{ "pgn": "...", "depth": 12 }`
request.

All API calls now require bearer authentication. Job status/results/cancellation
enforce ownership; see [security](backend-security.md), [operations](backend-operations.md)
and the consolidated [API contract](backend-api.md).

Synchronous reviews share the job worker pool, queue, deadline, cancellation
context and engine limits. They are not stored in the job registry, so completed
synchronous traffic cannot consume `review.jobs.max-retained` capacity and never
appears in `GET /api/reviews/jobs/{id}`. Queue saturation therefore returns the
same immediate 503 `REVIEW_QUEUE_FULL`, and a deadline breach returns 504
`JOB_TIMEOUT`, for both APIs.

## Endpoints

| Request | Response |
| --- | --- |
| `POST /api/reviews/jobs` | 202 job snapshot, with a `Location` header pointing to its status endpoint. |
| `GET /api/reviews/jobs/{id}` | 200 job snapshot, including state, timestamps, deadline and optional sanitized error. |
| `GET /api/reviews/jobs/{id}/result` | 200 original, **unwrapped** review payload on success. |
| `DELETE /api/reviews/jobs/{id}` | 200 snapshot; cancels queued/running work. Repeated cancellation is idempotent and cannot change terminal outcomes. |

Snapshots contain `id`, `state`, `submittedAt`, `startedAt`, `finishedAt`,
`deadlineAt`, and `error`. UUIDs are generated server-side. Snapshots do not
contain the PGN or player metadata. Responses use `Cache-Control: no-store`.

States are `QUEUED`, `RUNNING`, `SUCCEEDED`, `FAILED`, `CANCELLED`, and
`TIMED_OUT`. The final four states are terminal; late results never overwrite
cancellation, timeout or failure. No partial result is published.

Errors retain `{status, code, message}` and never echo exception details:

- Invalid request fields/JSON: immediate 400 `INVALID_REQUEST`.
- PGN parsing is background work: accepted jobs with bad PGNs become `FAILED`,
  with 400 `INVALID_PGN` from the result endpoint.
- Queue full: immediate 503 `REVIEW_QUEUE_FULL`. Retention capacity reached:
  503 `REVIEW_JOB_CAPACITY`. Shutdown: 503 `REVIEW_UNAVAILABLE`.
- Pending result: 409 `JOB_NOT_READY`. Cancelled result: 409 `JOB_CANCELLED`.
- Deadline: 504 `JOB_TIMEOUT`. Per-operation timeout: 504 `ENGINE_TIMEOUT`.
  Both lead to `TIMED_OUT`.
- Engine I/O failures: `FAILED`, result 503 `ENGINE_UNAVAILABLE`. Unexpected
  failures: `FAILED`, result 500 `INTERNAL_ERROR`.
- Unknown/expired ID: 404 `JOB_NOT_FOUND` (also applies to cancellation).

## Default limits and configuration

All properties below are optional. They apply to a single application instance.

| Property | Default | Scope |
| --- | --- | --- |
| `review.jobs.workers` | 2 | Fixed worker count shared by synchronous and asynchronous reviews; no caller-runs fallback. |
| `review.jobs.queue-capacity` | 8 | Bounded FIFO queue shared by both APIs; excess submissions are rejected. |
| `review.jobs.deadline-millis` | 120000 | Whole request, **including queue wait**, parsing, cache/permit waits, evaluations and advanced analysis. For the synchronous endpoint the clock starts when the HTTP request arrives. |
| `review.jobs.max-retained` | 100 | Active plus retained terminal records. At capacity, the oldest terminal record is evicted; active reviews are never evicted. |
| `review.jobs.retention-millis` | 600000 | Terminal records/results expire 10 minutes after finishing, and may be evicted earlier under retention pressure. |
| `stockfish.max-processes` | 2 | Process permits shared by synchronous and asynchronous callers. |
| `stockfish.timeout-millis` | 15000 | Per-engine-operation watchdog and maximum process-permit wait. |
| `stockfish.cache-capacity` | 256 | Maximum cached engine outputs; 0 disables result caching. |
| `stockfish.cache-ttl-millis` | 300000 | Cached outputs are reusable for 5 minutes. |
| `review.http.max-body-bytes` | 65536 | Raw JSON limit for both review endpoints, enforced before deserialization (also for chunked bodies). |
| `review.http.body-readers` | 16 | Concurrent body readers; excess requests get an immediate 503 `REVIEW_UNAVAILABLE`. |
| `server.tomcat.threads.max` | 32 | Servlet threads. Deferred reviews release them while queued/running. |
| `server.tomcat.threads.max-queue-capacity` | 32 | Bounded servlet task queue; excess connections are refused rather than queued without limit. |
| `server.tomcat.max-connections` | 128 | Concurrent connections. |
| `server.tomcat.accept-count` | 32 | OS accept backlog once `max-connections` is reached. |
| `server.tomcat.connection-timeout` | 10s | Request-line/body read timeout. |
| `server.tomcat.keep-alive-timeout` | 10s | Idle keep-alive timeout. |
| `server.tomcat.max-swallow-size` | 64KB | Bytes swallowed for an aborted or oversized upload. |

`review.http.max-body-bytes` is a deployment-level raw body cap; the existing
10,000-character PGN limit still applies after decoding. Both limits are
independent: the raw cap rejects oversized JSON (413 `REVIEW_BODY_TOO_LARGE`)
before Jackson allocates it, while the PGN cap rejects a small JSON envelope
with a long PGN (400 `INVALID_REQUEST`). The filter matches the decoded,
normalized review path (including percent-encoded and matrix-parameter variants),
so an encoded URL cannot bypass the cap. Reverse proxies or ingress controllers
in front of the application must enforce an equivalent or smaller request-body
limit and read timeout; Tomcat's `maxHttpFormPostSize`/`maxPostSize` do **not**
apply to `application/json`.

Limits must be positive, except cache capacity may be zero. Retention is bounded
by evicting the **oldest terminal** record first (ordered by finish time, not
submission time) whenever accepting a submission would exceed
`review.jobs.max-retained`. Active queued/running reviews are never evicted. A
submission is rejected with 503 `REVIEW_JOB_CAPACITY` only when every retained
slot is occupied by active reviews, so a slow backlog cannot be displaced by new
traffic. Terminal records also expire after `review.jobs.retention-millis`;
cleanup runs on access and submission plus a periodic sweep (at most every 60
seconds), so an untouched record may disappear up to one sweep interval after
its TTL. Evicted and expired IDs both return 404 `JOB_NOT_FOUND`; results are
never silently replaced by a different job. Synchronous requests retain nothing
and are exempt from retention. Cancelled queued tasks and their deadline timers
are removed immediately. There is at most one scheduled deadline per accepted
review, plus one retention cleanup task.

Cancellation/deadline signals both interrupt the worker and forcibly terminate
its registered engine process, including blocked native reads. The same applies
to a synchronous request whose client disconnects, times out, or whose deadline
expires; a disconnect cancels only that request's review. Registration is
atomic with cancellation, so an engine finishing startup after cancellation is
also terminated. Process handles are detached from the cancellation context
before native termination, so a slow OS kill never blocks worker registration,
unregistration or another cancellation behind a shared monitor. Process cleanup
waits for exit, retries after forced kill, and preserves interruption; cleanup
can take up to two 2-second waits beyond the logical deadline. Thread-local
execution state is removed when work exits. Interrupting a worker never sets the
interrupt flag on a servlet or timer thread. Application shutdown cancels all
outstanding reviews and shuts down both executors.

Terminal side effects (interrupting the worker, killing native processes and
completing the deferred response) run outside the job-lifecycle monitor. That
ordering prevents a deadlock between a worker needing the monitor to start or
finish, MVC completing the request, and `Process.destroyForcibly()`.

## Deduplication and cache safety

Each review evaluates an exact FEN once, including missing-score results within
that review. Across callers, a bounded LRU engine cache keys on **full FEN,
requested depth, and mode/MultiPV count**, within a fixed engine instance/path.
FEN clocks are not stripped; board-only/transposition caching could be unsafe.
PGNs, player information, classifications and full review results are **not**
cached across jobs. Each submitted job gets a separate ID and fresh metadata.

Only successful outputs with scores and at least the requested search depth
are cached. Exceptions, incomplete searches and missing scores are not cached.
MultiPV records and their PV lists are immutable. Fixed-size interruptible lock
stripes serialize identical cache fills without an unbounded in-flight map.
Waiters never own another job's process; if its owner cancels, they retry after
that owner releases the lock. Different cache keys may occasionally share a lock
stripe, trading some parallelism for bounded memory. Cache expiry/restart is
needed after changing the engine binary/configuration in place.

## Verification

Run `./mvnw.cmd clean test` from `backend`. Tests cover concurrent admission and
queue saturation, synchronous/async shared capacity, prompt rejection beyond
workers+queue, queue-inclusive deadlines (including time spent before admission),
queued/running cancellation, simultaneous cancellation/completion races, client
disconnect, body-limit boundaries and reader saturation, terminal-state races,
oldest-terminal eviction by finish order, active-job preservation under retention
pressure, TTL expiry and resubmission, shutdown, HTTP success/error contracts,
native-read cancellation and reaping of a real child process, monitor-free process
termination, cache-lock and permit waits bounded by the deadline without killing
another review's process, process limits, concurrent cache fills, cancellation
isolation, key separation, eviction/TTL, and exclusion of incomplete/failed
outputs. Tests use latches to coordinate concurrent work; watchdog/TTL assertions
allow bounded waits. Existing sync API and real-Stockfish smoke tests remain intact.

Concurrency/lifecycle APIs follow the pinned Java 21 and Spring 7.0.10 docs:
[ThreadPoolExecutor](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html),
[ScheduledThreadPoolExecutor](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ScheduledThreadPoolExecutor.html),
[DeferredResult](https://docs.spring.io/spring-framework/docs/7.0.10/javadoc-api/org/springframework/web/context/request/async/DeferredResult.html),
and [Spring lifecycle callbacks](https://github.com/spring-projects/spring-framework/blob/v7.0.10/framework-docs/modules/ROOT/pages/core/beans/annotation-config/postconstruct-and-predestroy-annotations.adoc).
Tomcat connector defaults and the `maxPostSize` scope are documented at
[Tomcat 11 HTTP connector](https://tomcat.apache.org/tomcat-11.0-doc/config/http.html).

## Remaining production risks

- This is intentionally in-memory and single-instance: restarts lose jobs and
  results; multi-instance deployments require sticky routing or shared storage.
- Stateless bearer authentication, job ownership and per-caller quotas are
  enforced. No endpoint lists jobs or accepts caller-selected IDs. Tokens are
  operator-provisioned, not a self-service account system.
- Bounds limit review/process counts, not total result bytes or engine output-line
  size. The existing PGN length limit is after decoding; the raw JSON cap applies
  before it. Reverse proxies and ingress controllers must still enforce their own
  body-size, read-timeout and concurrency limits, because a client can stream
  slowly up to the configured body cap. Adjust JVM memory and engine settings for
  deployment.
- The synchronous endpoint now shares admission and a whole-review deadline, but
  it is still a single-instance in-memory queue. A deployment with multiple
  instances gives each instance its own workers, queue and engine permits.
- Results are retained only in memory and only until their TTL or oldest-first
  eviction under retention pressure. A client holding an ID can receive 404
  `JOB_NOT_FOUND` earlier than `review.jobs.retention-millis`; fetch results
  promptly and do not treat IDs as durable storage. Authenticated callers still
  share the global retention pool within their quotas.
- Java parsing/analysis is cooperatively cancellable between stages/positions;
  arbitrary non-interruptible CPU code cannot be forcibly stopped safely. Workers
  remain occupied until such code exits; no replacement workers exceed the cap.
  Native termination/reaping is best-effort if the OS fails to kill a process.
- Protected low-cardinality operational metrics are available; see the operations
  guide. No job retry, progress
  percentage, durable delivery guarantee, or request-level idempotency is claimed.
