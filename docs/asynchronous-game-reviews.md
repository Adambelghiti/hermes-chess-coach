# Bounded asynchronous game reviews

The existing `POST /api/reviews/analyze` is unchanged: it blocks and returns the
same `GameAnalysisResponse`, including both side statistics and existing errors.
The new job API uses the same `{ "pgn": "...", "depth": 12 }` request.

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
| `review.jobs.workers` | 2 | Fixed async worker count; no caller-runs fallback. |
| `review.jobs.queue-capacity` | 8 | Bounded FIFO queue; excess submissions are rejected. |
| `review.jobs.deadline-millis` | 120000 | Whole job, **including queue wait**, parsing, cache/permit waits, evaluations and advanced analysis. |
| `review.jobs.max-retained` | 100 | Total records, including queued/running and terminal results; no unbounded history. |
| `review.jobs.retention-millis` | 600000 | Terminal records/results expire 10 minutes after finishing. Active work is never evicted. |
| `stockfish.max-processes` | 2 | Process permits shared by synchronous and asynchronous callers. |
| `stockfish.timeout-millis` | 15000 | Per-engine-operation watchdog and maximum process-permit wait. |
| `stockfish.cache-capacity` | 256 | Maximum cached engine outputs; 0 disables result caching. |
| `stockfish.cache-ttl-millis` | 300000 | Cached outputs are reusable for 5 minutes. |

Limits must be positive, except cache capacity may be zero. Result capacity
rejects new jobs until terminal records expire, rather than silently evicting
available results. Expiry runs periodically and on access/submission. Cancelled
queued tasks and their deadline timers are removed immediately. There is at
most one scheduled deadline per accepted job, plus one retention cleanup task.

Cancellation/deadline signals both interrupt the worker and forcibly terminate
its registered engine process, including blocked native reads. Registration is
atomic with cancellation, so an engine finishing startup after cancellation is
also terminated. Process cleanup waits for exit, retries after forced kill,
and preserves interruption; cleanup can take up to two 2-second waits beyond
the logical deadline. Thread-local execution state is removed when work exits.
Application shutdown cancels all outstanding jobs and shuts down both executors.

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
queue saturation, terminal-state races, queued/running cancellation, queue-inclusive
deadlines, expiry/capacity, shutdown, HTTP success/error contracts, native-read
cancellation and reaping, process limits, concurrent cache fills, cancellation
isolation, key separation, eviction/TTL, and exclusion of incomplete/failed outputs.
Tests use latches to coordinate concurrent work; watchdog/TTL assertions allow
bounded waits. Existing sync API and real-Stockfish smoke tests remain intact.

Concurrency/lifecycle APIs follow the pinned Java 21 and Spring 7.0.10 docs:
[ThreadPoolExecutor](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html),
[ScheduledThreadPoolExecutor](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ScheduledThreadPoolExecutor.html),
and [Spring lifecycle callbacks](https://github.com/spring-projects/spring-framework/blob/v7.0.10/framework-docs/modules/ROOT/pages/core/beans/annotation-config/postconstruct-and-predestroy-annotations.adoc).

## Remaining production risks

- This is intentionally in-memory and single-instance: restarts lose jobs and
  results; multi-instance deployments require sticky routing or shared storage.
- No authentication, ownership model or rate limiting exists. IDs act as bearer
  capabilities: anyone with an ID can retrieve/cancel that job. Keep this API
  behind trusted access controls/TLS, avoid logging IDs, and add authenticated
  ownership checks before using it as a multi-user public service. There is no
  endpoint listing jobs or accepting caller-selected IDs.
- Bounds limit job/process counts, not total result bytes or engine output-line
  size. The existing PGN length limit is after decoding; configure ingress raw
  body/read limits. Adjust JVM memory and engine settings for deployment.
- The synchronous endpoint still occupies servlet threads and does not have a
  whole-review deadline; it shares engine process limits and caching, not job
  admission/retention limits. Bound HTTP concurrency at ingress.
- Java parsing/analysis is cooperatively cancellable between stages/positions;
  arbitrary non-interruptible CPU code cannot be forcibly stopped safely. Workers
  remain occupied until such code exits; no replacement workers exceed the cap.
  Native termination/reaping is best-effort if the OS fails to kill a process.
- Add protected operational metrics and correlation IDs. No job retry, progress
  percentage, durable delivery guarantee, or request-level idempotency is claimed.
