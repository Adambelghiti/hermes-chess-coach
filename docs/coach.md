# Coach: daily report, weakness radar, AI plan and live practice

The coach analyses **only two configured Chess.com accounts**. On each refresh it
imports the **previous day's games**, keeps the mistakes and blunders, and turns
them into a daily report, a weakness radar and a short training plan. It also
tracks 7/30-day trends, reports opening repertoire and session/tilt patterns,
tracks a daily training streak, builds a personal puzzle trainer from your own
mistakes, replays brilliant moves, compares two days, refreshes once a day on a
schedule and can send a short summary notification. It provides unrated practice
games against Stockfish with a live verdict on each move. Nothing in this feature
is connected to a rated Chess.com game. A read-only demo mode can serve cached,
anonymised data behind Cloudflare Access.

## Configuration

Set the accounts before starting the backend or Compose stack:

```dotenv
COACH_ACCOUNTS=account_one,account_two
COACH_TIME_ZONE=Europe/Paris
COACH_MAX_GAMES_PER_ACCOUNT=50
COACH_ANALYSIS_DEPTH=12
COACH_PRACTICE_ANALYSIS_DEPTH=12
COACH_PUZZLE_ANALYSIS_DEPTH=12
COACH_DATA_DIR=data/coach
COACH_AI_ENABLED=false
COACH_AI_URL=http://localhost:11434
COACH_AI_MODEL=llama3.2
COACH_AI_TIMEOUT_SECONDS=10
COACH_DEMO_ENABLED=false
COACH_SCHEDULE_ENABLED=true
COACH_SCHEDULE_CRON="0 0 8 * * *"
COACH_NOTIFY_DISCORD_WEBHOOK=
COACH_NOTIFY_TELEGRAM_BOT_TOKEN=
COACH_NOTIFY_TELEGRAM_CHAT_ID=
COACH_NOTIFY_WEBHOOK_URL=
COACH_NOTIFY_EMAIL_TO=
COACH_NOTIFY_EMAIL_FROM=
CHESSCOM_MAX_RETRIES=2
CHESSCOM_RETRY_DELAY_MILLIS=250
```

| Variable | Default | Purpose |
| --- | --- | --- |
| `COACH_ACCOUNTS` | empty | Comma-separated Chess.com usernames, at most two. Blank entries and invalid usernames are rejected at startup. |
| `COACH_TIME_ZONE` | `UTC` | Time zone that defines the previous-day boundary. Set it to your local zone, for example `Europe/Paris`. |
| `COACH_MAX_GAMES_PER_ACCOUNT` | `50` | Safety cap on games imported per account for one day, 1–50. |
| `COACH_ANALYSIS_DEPTH` | `12` | Stockfish depth used for imported-game reviews, 1–20. This is separate from the review API's public depth. |
| `COACH_PRACTICE_ANALYSIS_DEPTH` | `12` | Stockfish depth used to classify your practice moves, 1–20. |
| `COACH_PUZZLE_ANALYSIS_DEPTH` | `12` | Stockfish depth used when you attempt a personal puzzle, 1–20. |
| `COACH_DATA_DIR` | `data/coach` | Directory for the persisted JSON dataset and puzzle progress. |
| `COACH_AI_ENABLED` | `false` | Enables the optional local Ollama call. The rule-based plan is always available. |
| `COACH_AI_URL` | `http://localhost:11434` | Ollama base URL. From Compose, use `http://host.docker.internal:11434`. |
| `COACH_AI_MODEL` | `llama3.2` | Ollama model name. |
| `COACH_AI_TIMEOUT_SECONDS` | `10` | Request timeout, 1–120 seconds. Keep it short: a timeout falls back to the rule-based plan instead of blocking the page. |
| `COACH_DEMO_ENABLED` | `false` | Serves cached data with anonymised accounts and rejects every mutating endpoint with `403 DEMO_READ_ONLY`. |
| `COACH_SCHEDULE_ENABLED` | `true` | Enables the daily background refresh. Manual refreshes still work when disabled. |
| `COACH_SCHEDULE_CRON` | `0 0 8 * * *` | Spring cron for the daily refresh, evaluated in `COACH_TIME_ZONE`. |
| `COACH_NOTIFY_DISCORD_WEBHOOK` | empty | Discord webhook URL for the post-refresh summary. |
| `COACH_NOTIFY_TELEGRAM_BOT_TOKEN` | empty | Telegram bot token; requires `COACH_NOTIFY_TELEGRAM_CHAT_ID`. |
| `COACH_NOTIFY_TELEGRAM_CHAT_ID` | empty | Telegram chat or channel id. |
| `COACH_NOTIFY_WEBHOOK_URL` | empty | Generic webhook receiving `{"text": "..."}`. |
| `COACH_NOTIFY_EMAIL_TO` | empty | Recipient for the email summary; requires `COACH_NOTIFY_EMAIL_FROM`. |
| `COACH_NOTIFY_EMAIL_FROM` | empty | Sender address for the email summary. |
| `CHESSCOM_MAX_RETRIES` | `2` | Extra attempts for transient Chess.com failures (timeouts, 429 and 5xx). |
| `CHESSCOM_RETRY_DELAY_MILLIS` | `250` | Base delay for exponential backoff between attempts. |

Usernames are lowercased and de-duplicated. Because accounts come only from the
environment, the browser cannot point the coach at another player's history.

With Compose the dataset is bind-mounted from `./data/coach` into the backend
container, and the directory is gitignored. On Linux hosts, create it with
ownership for the container user before the first refresh:

```bash
mkdir -p data/coach
sudo chown 10001:10001 data/coach
```

On Docker Desktop for Windows the bind mount works without that step.

### Per-owner storage

Every bearer token is an **owner**. The default owner (`default`, used by tests
and by data written before ownership existed) keeps files at the root of
`COACH_DATA_DIR`. Any other owner uses a subdirectory named after the
authenticated principal, for example `data/coach/developer/dataset.json`.
`dataset.json`, `puzzles.json`, `training.json` and the practice-game registry are
all scoped this way. A non-default owner that has no file yet reads the legacy
root file once, then writes its own copy, so upgrading does not hide an existing
dataset.

Owner names are restricted to `[A-Za-z0-9_-]{1,64}` before they touch the
filesystem. The browser cannot choose an owner: it comes from the bearer token
resolved by the security filter. Two tokens therefore never share insights,
puzzle schedules, training streaks or practice games.

### Read-only demo mode

Set `COACH_DEMO_ENABLED=true` to publish the coach without exposing personal
accounts. In this mode:

- Account usernames become stable aliases (`Player 1`, `Player 2`) and opponents
  become `Opponent`; the worst-game and puzzle payloads are masked the same way.
  Source game URLs are removed, because a Chess.com game link would reveal the
  real names on the public game page.
- Data is always served from the persisted dataset and caches. No Chess.com
  request is made, so the demo works without credentials or network access.
- `POST`/`DELETE` coach endpoints (refresh, practice, puzzle attempts, drill
  completion) return `403` with `{"code":"DEMO_READ_ONLY"}`. The frontend shows
  the server message.
- The dashboard and coach page stay fully browsable, including trends, the
  opening/session report, the brilliant gallery and day comparison.

Put the demo behind a proxy that authenticates visitors, for example Cloudflare
Access, and forward the authenticated identity as the bearer token expected by
the backend. Keep `/actuator/**`, the review API and Stockfish disabled or
unreachable on that host. Do not rely on the alias masking as the only access
control: it protects names, not the data itself.

## Refresh and storage

### Local AI (optional)

The conversational coach uses Ollama's
[`POST /api/generate`](https://raw.githubusercontent.com/ollama/ollama/main/docs/api.md)
with `stream: false`. Start Ollama and pull a model first:

```bash
ollama pull llama3.2
```

Then set `COACH_AI_ENABLED=true` and point `COACH_AI_URL` at the server. Compose
adds a `host.docker.internal:host-gateway` mapping so the container can reach an
Ollama server on the host. If the model is offline, slow or returns an unusable
response, the backend logs a warning and returns the deterministic rule-based
note instead. The UI labels the source as **Local AI** or **Rule-based**.

Only aggregate statistics are sent to the model: date, game/mistake/blunder/
brilliant counts, average CPL, radar shares, phase counts and top pattern/piece
keys. Usernames, opponent names, URLs, PGN and SAN are never included. The AI URL
is environment-only, must use `http` or `https`, and must not contain credentials.

## Refresh and storage

`POST /api/coach/refresh` starts a background import and returns `202` with a
status snapshot. The job:

1. Computes the previous day in `COACH_TIME_ZONE`.
2. Reads the account archives from the public Chess.com API.
3. Keeps only games whose end time falls on that day.
4. Reviews each uncached game at `COACH_ANALYSIS_DEPTH`.
5. Records the account's flagged moves, brilliant-move count and average CPL.
6. Saves the compact dataset atomically to the owner's `dataset.json` (the root
   `COACH_DATA_DIR/dataset.json` for the default owner).

Games are cached by Chess.com URL. A later refresh analyses only new games, plus
cached games whose stored metrics predate `CURRENT_METRICS_VERSION` (a one-time
backfill for games that fall inside the current day window). Older cached games
remain in the dataset so you can browse earlier dates. An unreadable dataset is
ignored and rebuilt on the next refresh. Delete `dataset.json` to force a full
re-analysis. Refresh state is held in memory and resets to `IDLE` when the
backend restarts; the dataset itself survives.

The persisted record stores:

- Game identity: URL, account, colour, opponent name/rating, result, played time,
  ECO, opening name, move count and time class.
- Daily metrics: `brilliantMoves`, `averageCentipawnLoss` (over the account's
  analysed moves with a non-null CPL, rounded to one decimal) and
  `metricsVersion`.
- Brilliant evidence for the gallery: move, ply, SAN/UCI, before/after FEN,
  best move, evaluation, mate distance, sacrifice value and reason.
- For each flagged move: ply, move number, colour, SAN/UCI, before/after FEN,
  classification, centipawn loss, phase, moved piece, destination square and
  heuristic patterns. FENs are retained so patterns can be recomputed when a
  rating filter is applied.

## Scheduled refresh and notifications

`CoachScheduler` runs the same refresh as the **Refresh games** button once a
day. The cron is environment-only (`COACH_SCHEDULE_CRON`) and is evaluated in
`COACH_TIME_ZONE`, so the browser cannot change when it runs. Set
`COACH_SCHEDULE_ENABLED=false` to turn it off while keeping manual refreshes.

After a refresh succeeds, the backend publishes a `CoachRefreshCompletedEvent`.
`CoachNotificationService` builds a short plain-text summary and sends it to
every configured channel:

- Discord webhook.
- Telegram bot (`COACH_NOTIFY_TELEGRAM_BOT_TOKEN` and
  `COACH_NOTIFY_TELEGRAM_CHAT_ID`).
- Generic JSON webhook (`{"text": "..."}`).
- Email through Spring Mail (`COACH_NOTIFY_EMAIL_TO` and
  `COACH_NOTIFY_EMAIL_FROM`, plus the standard `SPRING_MAIL_HOST`,
  `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME` and `SPRING_MAIL_PASSWORD`).

The summary contains the date, games, mistakes, blunders, brilliants, average
CPL, worst game and top weakness. Notifications are best-effort: a broken
channel is logged and the remaining channels still receive the message. A
notification failure never marks the refresh as failed. Webhook URLs are
environment-only, must use `http`/`https`, must contain a host and must not embed
credentials.

## Daily report

`GET /api/coach/insights?minRating=&maxRating=&date=&trendDays=` returns the
report for one day. `date` is an ISO date (`YYYY-MM-DD`); when omitted it
defaults to yesterday in `COACH_TIME_ZONE`. Both rating parameters are optional
and filter games by **opponent** rating; games without an opponent rating are
excluded when a filter is active. `trendDays` is the trend window, 7–90 and
defaults to `30`.

The daily object includes:

- Games played.
- Mistakes and blunders.
- **Brilliant moves** — moves classified `BRILLIANT` or carrying Brilliant
  evidence.
- **Average CPL** across the day's games, or `null` when no CPL samples exist.
- **Worst game** — the game with the highest average CPL, with its URL, opponent,
  colour, result, move count and blunder count.

## Insights

The same response aggregates the selected day's flagged moves:

- **Openings** — ECO plus opening name, flagged-move count, games and examples.
- **Move numbers** — buckets `1-10`, `11-20`, `21-30`, `31-40`, `41+`.
- **Phases** — opening, middlegame and endgame, split by your colour.
- **Pieces** — the piece moved on each mistake or blunder.
- **Squares** — all 64 destination squares, suitable for a heatmap.
- **Patterns** — `HANGING_PIECE`, `MISSED_CAPTURE`, `QUEEN_EARLY`, or
  `UNCLASSIFIED`.

Pattern detection is deliberately cheap and heuristic. It uses static-exchange
checks for loose pieces and missed captures, and flags queen moves up to move 10.
It is not a full tactical-motif classifier, so treat the labels as hints rather
than ground truth.

## Opening repertoire and session/tilt

Two report blocks are computed over the same trend window and rating filter:

- **Opening repertoire** (`repertoire`) — one row per ECO + opening name + colour
  with games, wins/draws/losses, win rate, average CPL, mistakes, blunders and
  mistakes per 100 moves. This answers "which opening actually costs me points?"
  rather than only "where did I blunder?". You can play the same ECO as both
  colours, so colour is part of the key.
- **Sessions and tilt** (`sessions`) — a time-class split (bullet/blitz/rapid and
  any other Chess.com class), games by time of day, number of sessions, average
  session length, longest losing run, and the blunder rate after three
  consecutive losses compared with the overall rate. Sessions are separated by a
  30-minute gap; the insight line calls out tilt only when the sample supports it.

Both blocks are aggregate-only and never include usernames or game URLs.

## Brilliant gallery

`GET /api/coach/brilliants?minRating=&maxRating=&limit=` lists the brilliants
stored with imported games, newest first (`limit` defaults to 50 and is capped at
100). Each item carries the move, before/after FEN, engine-best move, evaluation,
time class, opponent and the **evidence** that triggered the label:
`sacrificeValue` and `reason`.

The detector treats a moved piece as offering its full destination risk, not just
the incremental change. That matters for a move such as `Nxf7` on an already
attacked square: the knight is worth 300 and the pawn on f7 is 100, so the offer
is 200 and the move is brilliant even though the destination was contested
before. Unmoved pieces keep the incremental sacrifice value.

`GET /api/coach/compare?from=&to=&minRating=&maxRating=&trendDays=` returns two
full insights reports under `fromInsights` and `toInsights` plus the two dates.
The frontend renders games, flagged moves, mistakes, blunders, brilliants and
average CPL side by side, colouring improvements. The same rating filter and
trend window apply to both days.

## Weakness radar

The response also contains seven radar metrics. Each metric has a `count` (number
of flagged moves on that axis) and a `value` (its share of all flagged moves,
0–100):

| Axis | Meaning |
| --- | --- |
| `OPENING` | Flagged moves in the opening. |
| `MIDDLEGAME` | Flagged moves in the middlegame. |
| `ENDGAME` | Flagged moves in the endgame. |
| `TACTICS` | Flagged moves carrying a tactical pattern such as a hanging piece or missed capture. |
| `KING_SIDE` | Destination square on files e–h. |
| `QUEEN_SIDE` | Destination square on files a–d. |
| `PAWN_ENDGAME` | Pawn moves flagged in the endgame. |

The Angular frontend renders this as an SVG spider chart on the Dashboard and on
the Coach page. A larger spoke means a bigger share of that day's mistakes, so
use it as a training pointer, not as an absolute strength rating. A quiet day
with one mistake can produce a spiky chart; collect several days before drawing
strong conclusions.

## Multi-day trends and baseline

The insights response also contains:

- `trendDays` — the requested window (7 by default in the UI, 30 on first load).
- `trend` — one entry per calendar day, including days without games, so the
  chart shows real gaps. Each entry carries games, moves, mistakes, blunders,
  brilliant moves, average CPL and mistakes per 100 moves.
- `baselineRadar` — the seven radar axes aggregated over the whole window,
  excluding the selected day. The UI draws it as a dashed polygon behind today's
  radar, so the selected day can be compared with your recent normal.

The UI offers a **7 days / 30 days** toggle and two SVG line charts: average CPL
and mistakes per 100 moves. All three views respect the opponent-rating filter
and the selected date. Days after the selected date are never included, which
keeps a historical view honest.

## Personal puzzle trainer

`GET /api/coach/puzzles?dueOnly=true&limit=&minRating=&maxRating=&date=`
returns puzzles built from your own `MISTAKE` and `BLUNDER` moves. The position
shown is the FEN **before** the mistake, so the task is to find the move you
should have played. The list endpoint never calls Stockfish and never returns an
answer, which keeps the tab fast and avoids leaking the solution.

`POST /api/coach/puzzles/{id}/attempt` with `{"uci":"e2e4"}` validates the move,
asks the engine for its preferred line, and returns correctness plus the engine
line in UCI and SAN. The engine is consulted only on attempt.

Progress is stored in `<COACH_DATA_DIR>/puzzles.json`, keyed by a hash of the
game URL, ply, played UCI and before-FEN. Correct answers advance a
spaced-repetition schedule of 1, 3, 7, 14, 30 and 60 days. A wrong answer resets
the streak and schedules the puzzle for tomorrow. The UI shows due and total
counts, attempt/success history, the board, and the revealed engine line.

## Conversational coach

`GET /api/coach/narrative?minRating=&maxRating=&date=` returns:

```text
CoachNarrativeResponse {
  date: string,
  source: "AI" | "RULE_BASED",
  headline: string,
  narrative: string,
  drills: string[],
  generatedAt: string,
  week: {
    from: string, to: string,
    games: number, mistakes: number, blunders: number,
    brilliantMoves: number, averageCentipawnLoss: number | null,
    previousGames: number, previousMistakes: number,
    previousBlunders: number, previousAverageCentipawnLoss: number | null
  } | null
}
```

The rule-based note is always generated first. It names the day's counts, the
largest radar axis and a concrete training focus, then adds up to three drills.
When the local model is enabled and returns text, only the prose is replaced; the
headline and drills remain deterministic. This keeps the plan available when the
model is unavailable and avoids sending personal data to it. The prompt also
receives the trailing-7-day aggregate (`week`) so the note can speak about the
last week without seeing individual games.

`POST /api/coach/narrative/follow-up` with
`{"question":"How are my tactics?"}` answers a constrained question against the
same aggregate report. Only six topics are recognised — openings, middlegame,
endgame, tactics, time management and training plan — and the answer is
rule-based, built only from the aggregate report. It never includes usernames,
game URLs, PGN or SAN. The response echoes the question, the answer, the source
and the matched topics. The frontend keeps the form next to the narrative and
shows the answer inline.

Narratives are cached per owner, dataset generation, date and rating filter for
15 minutes so a page load does not call Ollama synchronously every time. If the
model times out, the fallback is cached too, which prevents an outage from
retrying on every request. **New tip** bypasses the cached value only after the
dataset changes or the cache expires.

The frontend loads this automatically after the insights.

## Training plan tracker

`GET /api/coach/training?date=&minRating=&maxRating=` turns the weakest radar
axes into a small drill list. Drill ids are stable: a radar axis (`OPENING`,
`TACTICS`, `ENDGAME`, and so on) or `GENERIC_1..3` when the radar is empty. Each
drill carries:

- `completedToday`, total `completions`, and its current `streak`.
- `currentShare` — the axis share on the selected day.
- `nextDayShare` — the axis share on the following day, but only when that day
  has games; otherwise `null`.

The plan also reports `completedToday`, the overall active-day `streak` and the
`longestStreak`. A run ends today when today is completed, otherwise yesterday;
missing a day breaks it.

`POST /api/coach/training/complete` with
`{"drillId":"TACTICS","date":"2026-12-05"}` records the completion and returns
the refreshed plan. It is idempotent: completing the same drill on the same day
does not duplicate history. Completions live in `training.json` next to the
dataset, so clearing the analysis cache never erases a streak. Both endpoints are
owner-scoped and refused in demo mode.

The Insights tab renders this as a checklist. The **next day** column is the
feedback loop: if you practise tactics today, the next day's tactics share shows
whether the focus moved.

## Live practice

Practice games are unrated and run entirely inside the app:

| Method/path | Purpose |
| --- | --- |
| `POST /api/coach/practice/games` | Start a game with `{rating, color}`; returns `201`. |
| `GET /api/coach/practice/games/{id}` | Read the current position and move list. |
| `POST /api/coach/practice/games/{id}/moves` | Play `{uci}`; replies with your verdict and the engine's reply. |
| `POST /api/coach/practice/games/{id}/resign` | Resign the game. |
| `DELETE /api/coach/practice/games/{id}` | Validate a game; practice games expire in memory. |

Choose an approximate opponent rating from 400 to 2800. The engine's strength is
a **depth proxy**, not a calibrated Elo: lower ratings get a shallower search.
This is intentionally simple and will not match a human or Chess.com bot of the
same nominal rating.

Each player move is evaluated at `COACH_PRACTICE_ANALYSIS_DEPTH` before the
engine replies, so the response carries a classification, centipawn loss,
engine-best move and a short comment. The frontend colours the move row, tints
the from/to squares on the board, and shows the latest feedback. Because the
game is local and unrated, live engine feedback does not create a fair-play
issue. Do not use these suggestions to assist a rated online game.

Practice games are held in memory, capped at 100 concurrent records, and are
lost on restart. The JSON dataset is not written during practice.

## Caching, retries and metrics

The coach avoids synchronous work on the request path:

- **Insights cache** — keyed by owner, dataset `generatedAt` and size, date,
  rating filter and trend window. It is a bounded LRU of 64 entries and is cleared
  when a refresh starts, so a new dataset is never served under an old key.
- **Narrative cache** — keyed the same way but with a 15-minute TTL, also bounded
  at 64. This keeps Ollama off the page-load path and stops a slow or offline
  model from being retried for every visitor.
- **Puzzle list** — reads only the persisted dataset; Stockfish is consulted on
  attempt, not on list.

Outbound Chess.com calls retry transient failures with exponential backoff.
`CHESSCOM_MAX_RETRIES` (default `2`) is the number of extra attempts;
`CHESSCOM_RETRY_DELAY_MILLIS` (default `250`) is the base delay. Timeouts, 429 and
5xx responses are retried; other 4xx responses are not. Exhausted retries fail the
refresh with a clear status instead of hanging.

Operational counters are aggregate-only and never tagged with usernames, URLs or
narrative text:

| Metric | Meaning |
| --- | --- |
| `coach.chesscom.failures` | Chess.com requests that failed after retries |
| `coach.chesscom.retries` | Chess.com requests retried |
| `coach.refresh.duration` | Refresh duration, tagged `outcome=success|failure` |
| `coach.ai.failures` | Narrative requests that fell back after an AI failure |
| `coach.cache.requests` | Cache hits/misses, tagged by `cache` and `result` |

They appear under `/actuator/metrics` with the other OPS-only metrics.

## Frontend

The `/coach` route has five tabs:

- **Insights** — account summaries, refresh progress, a date picker (defaults to
  yesterday), opponent-rating filter, daily metric cards, the opening repertoire,
  the session/tilt report, the training checklist, the weakness radar with its
  baseline overlay, the conversational coach with weekly comparison and
  follow-ups, 7/30-day CPL and mistakes-per-100-moves trends, opening/phase/
  piece/pattern bars and a 64-square destination heatmap.
- **Gallery** — brilliant moves with a replay board, the before/after toggle and
  the classification evidence.
- **Compare** — two date pickers and a side-by-side table with deltas.
- **Puzzles** — a due-puzzle queue, a clickable board for the position before
  each mistake, attempt/success history, and the revealed engine line after an
  attempt.
- **Practice** — rating and colour selection, a clickable board, live coach
  feedback, and a move list coloured by classification.

The layout collapses to a single column below 640px: the tab bar wraps, tables
scroll horizontally inside their panel, and the board keeps its aspect ratio.
Charts expose an accessible `<title>`/`aria-label` so a screen reader can name the
selected day's CPL and radar shape instead of announcing an unlabelled `<svg>`.

The Dashboard also shows yesterday's report, the worst game by CPL, the weakness
radar and the current training focus, so the first screen answers "what should I
work on today?".

The shared board also tints review move squares by classification and the review
move list colours each row, so mistakes and blunders are visible at a glance.

## Testing

Backend tests run with `./mvnw test` (Windows: `.\mvnw.cmd test`). Frontend unit
tests and the production build run with `npm test -- --watch=false` and
`npm run build`.

The Playwright suite drives the real Angular app against a stubbed coach API, so
the daily flow is deterministic and does not need Stockfish, Chess.com or a
seeded dataset:

```bash
cd frontend
npm run e2e:install
npm run e2e
```

It covers loading accounts and insights, completing a drill, the weekly
comparison, a follow-up question, brilliant replay, day comparison, the puzzle
queue, starting a practice game, bearer-token propagation and the demo read-only
message. CI runs backend verification, frontend tests/build and this suite on
every pull request.

## Limitations

- The coach only imports days that still exist in the Chess.com public archives.
- Brilliant detection is Chess.com-inspired, not a reproduction of Chess.com's
  proprietary classifier.
- The rule-based drills are heuristic. The AI note is optional and can be
  disabled entirely.
- Puzzle correctness compares your move with the engine's top choice at
  `COACH_PUZZLE_ANALYSIS_DEPTH`; an equally good alternative is marked wrong.
- Notifications are one-way summaries. There is no reply handling or delivery
  retry beyond the next scheduled refresh.
- The dataset, puzzle progress and training history are instance-local JSON, one
  directory per owner; there is no database migration path or cross-instance
  sync.
- Demo mode masks names but still serves the underlying aggregate data. Put it
  behind an authenticating proxy and do not expose the review API on the same
  host.
