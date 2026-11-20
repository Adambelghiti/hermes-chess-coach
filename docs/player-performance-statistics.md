# Player performance statistics

`POST /api/reviews/analyze` preserves `moveCount`, `positions`, and `moves`,
and adds `statistics.white` and `statistics.black`. Each side contains:

| Field | Meaning |
| --- | --- |
| `color` | `WHITE` or `BLACK`; grouping uses the played move's side, not ply parity or player name. |
| `playerName`, `playerRating` | Metadata from that side's first move; null if unavailable or no moves were played. |
| `moveCount` | Number of plies played by this side, including moves without analysis. |
| `classificationCounts` | Counts of the final move classifications (including brilliant detection and best-move normalization). Every classification is present, with zero for unused categories. |
| `centipawnLossCount` | Number of moves contributing to the centipawn average. |
| `averageCentipawnLoss` | Sum of available centipawn losses divided by `centipawnLossCount`. Moves involving mate scores are excluded, not converted to arbitrary centipawn values. |
| `expectedPointsLossCount` | Number of moves contributing to the expected-points average. |
| `averageExpectedPointsLoss` | Sum of available mover-relative expected-points losses divided by `expectedPointsLossCount`, on a 0–1 scale, not a percentage. Mate evaluations are included. |

An average is **null**, not zero, when its sample count is zero. Both side
objects are returned even for an empty game. Classification totals may be
smaller than move counts when analysis is unavailable.

If either adjacent engine evaluation is null or contains neither centipawns
nor a mate score, the played move is retained with `analysis: null` and
`brilliantDetails: null`. It contributes to neither loss average nor any
classification count. A null centipawn score with a mate score is valid:
positive mate means expected points 1, negative or zero mate means 0 for the
side to move. The existing analysis converts the after-position score to the
mover's perspective and clamps losses at zero.

These are Hermes engine-derived performance summaries, **not official
Chess.com accuracy**. Expected points use the existing heuristic logistic
model (`1 / (1 + exp(-centipawns / 400))`), not a calibrated probability or
Chess.com's proprietary accuracy formula.

The original three-argument Java `GameAnalysisResponse` constructor remains
available for existing callers; it leaves `statistics` null. Responses from
the game-review service always supply statistics.

## Verification

Run `backend/mvnw.cmd clean test` (from `backend`, use `./mvnw.cmd clean test`).
Unit tests cover side grouping, classifications, independent denominators,
missing evaluations, empty games and mate scores. HTTP tests use Spring's
[MockMvc standalone setup](https://raw.githubusercontent.com/spring-projects/spring-framework/v7.0.10/framework-docs/modules/ROOT/pages/testing/mockmvc/hamcrest/setup.adoc)
for the pinned Spring Framework 7.0.10, exercising the real review and
statistics services with mocked engine/parser boundaries.
