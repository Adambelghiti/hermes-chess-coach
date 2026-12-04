# Coach: daily report, weakness radar, AI plan and live practice

The coach analyses **only two configured Chess.com accounts**. On each refresh it
imports the **previous day's games**, keeps the mistakes and blunders, and turns
them into a daily report, a weakness radar and a short training plan. It also
provides unrated practice games against Stockfish with a live verdict on each
move. Nothing in this feature is connected to a rated Chess.com game.

## Configuration

Set the accounts before starting the backend or Compose stack:

```dotenv
COACH_ACCOUNTS=account_one,account_two
COACH_TIME_ZONE=Europe/Paris
COACH_MAX_GAMES_PER_ACCOUNT=50
COACH_ANALYSIS_DEPTH=12
COACH_PRACTICE_ANALYSIS_DEPTH=12
COACH_DATA_DIR=data/coach
COACH_AI_ENABLED=false
COACH_AI_URL=http://localhost:11434
COACH_AI_MODEL=llama3.2
COACH_AI_TIMEOUT_SECONDS=25
```

| Variable | Default | Purpose |
| --- | --- | --- |
| `COACH_ACCOUNTS` | empty | Comma-separated Chess.com usernames, at most two. Blank entries and invalid usernames are rejected at startup. |
| `COACH_TIME_ZONE` | `UTC` | Time zone that defines the previous-day boundary. Set it to your local zone, for example `Europe/Paris`. |
| `COACH_MAX_GAMES_PER_ACCOUNT` | `50` | Safety cap on games imported per account for one day, 1–50. |
| `COACH_ANALYSIS_DEPTH` | `12` | Stockfish depth used for imported-game reviews, 1–20. This is separate from the review API's public depth. |
| `COACH_PRACTICE_ANALYSIS_DEPTH` | `12` | Stockfish depth used to classify your practice moves, 1–20. |
| `COACH_DATA_DIR` | `data/coach` | Directory for the persisted JSON dataset. |
| `COACH_AI_ENABLED` | `false` | Enables the optional local Ollama call. The rule-based plan is always available. |
| `COACH_AI_URL` | `http://localhost:11434` | Ollama base URL. From Compose, use `http://host.docker.internal:11434`. |
| `COACH_AI_MODEL` | `llama3.2` | Ollama model name. |
| `COACH_AI_TIMEOUT_SECONDS` | `25` | Request timeout, 1–120 seconds. |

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
6. Saves the compact dataset atomically to `<COACH_DATA_DIR>/dataset.json`.

Games are cached by Chess.com URL. A later refresh analyses only new games, plus
cached games whose stored metrics predate `CURRENT_METRICS_VERSION` (a one-time
backfill for games that fall inside the current day window). Older cached games
remain in the dataset so you can browse earlier dates. An unreadable dataset is
ignored and rebuilt on the next refresh. Delete `dataset.json` to force a full
re-analysis. Refresh state is held in memory and resets to `IDLE` when the
backend restarts; the dataset itself survives.

The persisted record stores:

- Game identity: URL, account, colour, opponent name/rating, result, played time,
  ECO, opening name and move count.
- Daily metrics: `brilliantMoves`, `averageCentipawnLoss` (over the account's
  analysed moves with a non-null CPL, rounded to one decimal) and
  `metricsVersion`.
- For each flagged move: ply, move number, colour, SAN/UCI, before/after FEN,
  classification, centipawn loss, phase, moved piece, destination square and
  heuristic patterns. FENs are retained so patterns can be recomputed when a
  rating filter is applied.

## Daily report

`GET /api/coach/insights?minRating=&maxRating=&date=` returns the report for one
day. `date` is an ISO date (`YYYY-MM-DD`); when omitted it defaults to yesterday
in `COACH_TIME_ZONE`. Both rating parameters are optional and filter games by
**opponent** rating; games without an opponent rating are excluded when a filter
is active.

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

## Conversational coach

`GET /api/coach/narrative?minRating=&maxRating=&date=` returns:

```text
CoachNarrativeResponse {
  date: string,
  source: "AI" | "RULE_BASED",
  headline: string,
  narrative: string,
  drills: string[],
  generatedAt: string
}
```

The rule-based note is always generated first. It names the day's counts, the
largest radar axis and a concrete training focus, then adds up to three drills.
When the local model is enabled and returns text, only the prose is replaced; the
headline and drills remain deterministic. This keeps the plan available when the
model is unavailable and avoids sending personal data to it.

The frontend loads this automatically after the insights and offers a **New tip**
button to regenerate it.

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

## Frontend

The `/coach` route has two tabs:

- **Insights** — account summaries, refresh progress, a date picker (defaults to
  yesterday), opponent-rating filter, daily metric cards, the weakness radar,
  the conversational coach with drills, opening/phase/piece/pattern bars and a
  64-square destination heatmap.
- **Practice** — rating and colour selection, a clickable board, live coach
  feedback, and a move list coloured by classification.

The Dashboard also shows yesterday's report, the worst game by CPL, the weakness
radar and the current training focus, so the first screen answers "what should I
work on today?".

The shared board also tints review move squares by classification and the review
move list colours each row, so mistakes and blunders are visible at a glance.

## Limitations

- The coach only imports days that still exist in the Chess.com public archives.
- Brilliant detection is Chess.com-inspired, not a reproduction of Chess.com's
  proprietary classifier.
- The rule-based drills are heuristic. The AI note is optional and can be
  disabled entirely.
- The dataset is instance-local JSON; there is no multi-user history or database
  migration path.
