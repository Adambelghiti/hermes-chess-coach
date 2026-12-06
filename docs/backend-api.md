# Backend architecture and frontend API contract

Java 21 / Spring Boot 4.1.2; JSON over HTTP. All `/api/**` endpoints require
`Authorization: Bearer <token>`. See [security](backend-security.md) for provisioning,
ownership, CORS and quotas. The Angular client in `frontend/` consumes this contract.

## Architecture

Controllers handle transport. `ReviewJobService` owns shared admission, caller
ownership, workers, queue, timers, cancellation and bounded result retention.
`GameReviewService` orchestrates PGN replay and analysis. `PgnParsingService` and
`ChessPositionService` validate/replay using chesslib 1.3.7. `StockfishService`
owns process permits, UCI lifecycle, deadlines, cache and coalescing.
`MoveAnalysisService` calculates expected points/loss; `AdvancedMoveAnalysisService`
integrates sacrifice/Brilliant evidence. SEE and bounded retained-offer proofs
provide tactical evidence; common-root validation keeps Brilliant decisions
separate from ordinary independent evaluations. Statistics aggregate by side.
`ChessComService` is a fixed-host bounded upstream adapter, not an arbitrary URL proxy.
`CoachAccountService` fixes the two allowed accounts; `CoachIngestionService`
imports and analyses their previous-day games; `CoachStore` persists the compact
JSON dataset; `CoachInsightsService` builds the daily report and weakness radar;
`CoachNarrativeService` wraps a local Dream/Ollama-style model behind
`CoachAiClient` with a deterministic rule-based fallback; and
`PracticeGameService` runs unrated engine games with live classifications.

## Endpoints

| Method/path | Success body |
| --- | --- |
| GET `/api/coach/status` | `{application,status,engine,version}`; `engine` is `CONFIGURED` only when the configured Stockfish binary resolves, **not** operational readiness |
| GET `/api/players/{username}` | `{username,title,url}` (nullable Chess.com fields) |
| GET `/api/players/{username}/archives` | `{archives: string[]}` |
| GET `/api/players/{username}/games/{year}/{month}` | `{games: [{url,pgn,time_class,end_time,white,black}]}`; side is `{username,rating,result}` |
| POST `/api/reviews/analyze` | 200 `GameAnalysisResponse` below; waits for complete review |
| POST `/api/reviews/jobs` | 202 job snapshot plus `Location` header |
| GET `/api/reviews/jobs/{id}` | 200 job snapshot; owner only |
| GET `/api/reviews/jobs/{id}/result` | 200 unwrapped `GameAnalysisResponse`; owner only |
| DELETE `/api/reviews/jobs/{id}` | 200 snapshot; owner-only idempotent cancellation |
| GET `/api/coach/accounts` | configured accounts, per-account game/flag counts and refresh snapshot |
| POST `/api/coach/refresh` | 202 refresh snapshot; starts the background import |
| GET `/api/coach/refresh` | current refresh snapshot |
| GET `/api/coach/insights?minRating=&maxRating=&date=&trendDays=` | daily report, radar, opening repertoire, session/tilt and mistake hotspots; `date` defaults to the previous day |
| GET `/api/coach/brilliants?minRating=&maxRating=&limit=` | brilliant moves with replay evidence, newest first |
| GET `/api/coach/compare?from=&to=&minRating=&maxRating=&trendDays=` | two full insights reports for side-by-side comparison |
| GET `/api/coach/training?date=&minRating=&maxRating=` | drill plan with streaks and next-day radar shares |
| POST `/api/coach/training/complete` | record `{drillId,date,minRating,maxRating}`; returns the refreshed plan |
| GET `/api/coach/narrative?minRating=&maxRating=&date=` | short coaching note, drills and trailing-week comparison; `source` is `AI` or `RULE_BASED` |
| POST `/api/coach/narrative/follow-up` | constrained `{question,date,minRating,maxRating}` answer over aggregate stats |
| POST `/api/coach/practice/games` | 201 practice game for `{rating,color}` |
| GET `/api/coach/practice/games/{id}` | current practice position and move list |
| POST `/api/coach/practice/games/{id}/moves` | play `{uci}`; returns your verdict and the engine reply |
| POST `/api/coach/practice/games/{id}/resign` | resign an active practice game |
| DELETE `/api/coach/practice/games/{id}` | validate a practice game; records expire in memory |
| GET `/actuator/health/liveness` | anonymous status-only health |
| GET `/actuator/health/readiness` | anonymous status-only health; 503 when DOWN |
| GET `/actuator/health`, `/actuator/metrics`, `/actuator/metrics/{name}` | OPS only |

Player names: 1-25 ASCII letters/digits/underscore/hyphen, case-insensitive and
normalized to lowercase before calling Chess.com. Archive year 2000-2100, month
1-12. Upstream absent resource returns 404; failure/overload returns 503. A
response that exceeds the configured upstream byte/time budget returns 502
`UPSTREAM_RESPONSE_TOO_LARGE` (for example, a very busy month) instead of the
generic 503. Player endpoint errors use the same `{status,code,message}` envelope
as reviews (`INVALID_REQUEST`, `PLAYER_NOT_FOUND`, `UPSTREAM_UNAVAILABLE`,
`UPSTREAM_RESPONSE_TOO_LARGE`, `INTERNAL_ERROR`).

Coach endpoints analyse only the accounts named by `COACH_ACCOUNTS` (at most
two, from the environment), persist their flagged moves as JSON, and offer
multi-day trends, opening/session reports, personal puzzles, a training tracker,
a brilliant gallery, day comparison and unrated practice games with live move
feedback. Data is scoped to the authenticated bearer-token principal; one token
cannot read or mutate another owner's dataset, puzzles, training history or
practice games. A refresh imports the **previous day** in `COACH_TIME_ZONE` and
can run on a schedule. Refresh is asynchronous: keep polling
`GET /api/coach/refresh` while `state` is `RUNNING`, then reload accounts and
insights. Practice and puzzle moves are UCI, for example `{ "uci": "e2e4" }`.
With `COACH_DEMO_ENABLED=true`, usernames are aliased and every mutating coach
endpoint returns 403 `DEMO_READ_ONLY`. Coach errors use `INVALID_REQUEST` (400),
`NOT_FOUND` (404), `COACH_NOT_READY` (409), `DEMO_READ_ONLY` (403) and
`COACH_UNAVAILABLE` (503). See [coach](coach.md) for configuration, limits and
the persisted schema.

The insights response adds `date`, `daily` and `radar` to the existing hotspot
buckets:

```text
CoachInsightsResponse {
  accounts: string[], generatedAt: string, date: string,
  games: integer, flaggedMoves: integer, minRating: integer|null, maxRating: integer|null,
  daily: {
    date: string, games: integer, mistakes: integer, blunders: integer,
    brilliantMoves: integer, averageCentipawnLoss: number|null,
    worstGame: {url,account,color,opponent,opponentRating,result,playedAt,
                moveCount,blunders,averageCentipawnLoss}|null
  },
  radar: [{key,label,count,value}],          // 7 axes, value is 0-100
  openings: CoachOpeningInsight[], moveNumbers: CoachCount[], phases: CoachPhaseInsight[],
  pieces: CoachCount[], squares: CoachCount[], patterns: CoachCount[],
  trend: [{date,games,moves,mistakes,blunders,brilliantMoves,
           averageCentipawnLoss,mistakesPer100Moves}],
  baselineRadar: [{key,label,count,value}], // same window, excludes selected day
  trendDays: integer                        // 7-90, default 30
}
```

`GET /api/coach/puzzles` accepts `dueOnly` (default `true`), `limit` (1-50),
`minRating`, `maxRating` and `date`, and returns `{puzzles,due,total}`. The list
never contains the solution. `POST /api/coach/puzzles/{id}/attempt` with
`{ "uci": "e2e4" }` returns `{id,correct,playedUci,bestMove,line,lineSan,
centipawns,mateIn,message,puzzle}` and reveals the engine line.

`GET /api/coach/narrative` returns
`{date,source,headline,narrative,drills,generatedAt}`. It always returns a
rule-based result; `source` becomes `AI` only when the optional local model is
enabled and answers. The prompt contains aggregate statistics only — no
usernames, opponent names, URLs or PGN.

Both review POSTs accept `{ "pgn": "[Result \"*\"]\n\n1. e4 e5 *", "depth": 8 }`.
`pgn` must be a nonblank string, at most 10,000 characters. `depth` is an optional
integer, default 12, range 8–16; quoted/fractional values are rejected. JSON is
capped at 65,536 bytes. Default maximum expanded history is 512 plies. Custom
starting positions use PGN `[SetUp "1"]` and `[FEN "..."]` headers; there is no
separate public FEN/search endpoint. Bad FEN, illegal moves and unsupported PGN
fail as INVALID_PGN. Result-only PGNs are valid zero-move games. One review is
one game, not a batch importer.

## Review response (unchanged)

```text
GameAnalysisResponse {
  moveCount: integer,
  positions: string[],                      // replayed FENs
  moves: AnalyzedMoveResponse[],
  statistics: {white: PlayerStatisticsResponse, black: PlayerStatisticsResponse}
}
AnalyzedMoveResponse {
  move: {ply, moveNumber, color, playerName, playerRating, uci, san, beforeFen, afterFen},
  analysis: {bestMove, beforeEvaluation, afterEvaluation, beforeMateIn, afterMateIn,
             centipawnLoss, beforeExpectedPoints, afterExpectedPoints,
             expectedPointsLoss, classification},
  brilliantDetails: {brilliant: boolean, reason: string, sacrificeValue: integer|null}|null
}
PlayerStatisticsResponse {
  color: string, playerName: string|null, playerRating: integer|null,
  moveCount: integer, classificationCounts: map<classification,integer>,
  centipawnLossCount: integer, averageCentipawnLoss: number|null,
  expectedPointsLossCount: integer, averageExpectedPointsLoss: number|null
}
```

Classifications: `BRILLIANT`, `BEST`, `EXCELLENT`, `GOOD`, `INACCURACY`, `MISTAKE`,
`BLUNDER`. Ply is one-based; color is `WHITE`/`BLACK`. Missing PGN names/ratings
remain null. UCI identifies engine/played moves; SAN is display notation.
Raw centipawn/mate evaluations are side-to-move-relative: `beforeEvaluation`
is the mover's score and `afterEvaluation` is the opponent's score. Negate the
after score when comparing from the mover's perspective; do not assume a
White-relative display. Expected points/loss already use the mover's perspective.
Mate scores may leave CP/loss null. Never treat null as zero.
Statistics use valid-loss denominators, not blindly total moves; empty averages
are null and classification-count keys include all enum values.
See [statistics details](player-performance-statistics.md).

## Async workflow and errors

Submit, retain the returned ID/Location, poll status about once per second, fetch
the result after SUCCEEDED, stop polling on any terminal state. Snapshot fields:
`id`, `state`, ISO-8601 `submittedAt`, nullable `startedAt`/`finishedAt`, `deadlineAt`,
nullable `error`. States: QUEUED → RUNNING → SUCCEEDED/FAILED/CANCELLED/TIMED_OUT;
queued work may terminate without running. No partial result/progress promise.
Cancellation cannot rewrite a completed outcome. Polling/result/cancellation
require the original identity, even for OPS. Jobs disappear on restart, expire
10 minutes after completion, or may be evicted sooner under retention pressure.

Review/security errors: `{status: integer, code: string, message: string}`.
Handle by HTTP status/code, not message text:

| HTTP | Codes |
| --- | --- |
| 400 | INVALID_REQUEST, INVALID_PGN |
| 401 | UNAUTHORIZED |
| 403 | JOB_FORBIDDEN, FORBIDDEN |
| 404 | JOB_NOT_FOUND |
| 409 | JOB_NOT_READY, JOB_CANCELLED |
| 413 | REVIEW_BODY_TOO_LARGE |
| 415 | UNSUPPORTED_MEDIA_TYPE (review endpoints require `application/json`) |
| 429 | RATE_LIMITED (Retry-After), CALLER_JOB_QUOTA |
| 503 | REVIEW_QUEUE_FULL, REVIEW_JOB_CAPACITY, REVIEW_UNAVAILABLE, ENGINE_UNAVAILABLE |
| 504 | JOB_TIMEOUT, ENGINE_TIMEOUT |
| 500 | INTERNAL_ERROR |

Proxy/firewall rejection bodies need not use this schema. Invalid request fields
are rejected before async admission; parsing/engine errors can occur after 202,
then appear in the snapshot and result endpoint. Do not retry non-idempotent
submissions blindly after a connection failure: request-level idempotency is not
implemented. Honor Retry-After and avoid using intermediary caches for reviews.

## Analysis limitations

Brilliant classification is **Chess.com-inspired, not a reproduction of proprietary
Chess.com logic**. SEE is same-square heuristic; retained offers use bounded
mate-in-one or safe-material-regain compensation proofs. Finite depth/roots and conservative evidence
checks can miss moves. Small calibration samples do not establish general
accuracy. Engine versions can change scores/classifications. See
[calibration](brilliant-calibration.md) for the measured Stockfish 19 results.
Public depth is 8–16; internal depth-20 calibration does not expand the HTTP API.
Each evaluation supplies a FEN, not a complete UCI game-history move list;
repetition/game-history-aware engine evaluation is therefore incomplete despite
retaining FEN clocks. Expected points use an approximate centipawn sigmoid, not
rating-calibrated win probabilities. Cancellation is cooperative for Java work,
with best-effort native cleanup; logical completion need not mean immediate OS exit.
