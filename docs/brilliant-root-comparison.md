# Brilliant-only consistent root comparison

## Audit and scope

Ordinary analysis compares two independent single-PV searches: the position
before the move (mover's perspective) and the position after it (opponent's
perspective, negated). Equal nominal depths are not identical search trees.
Clamping negative loss to zero can hide disagreement, and MultiPV can rank a
different move first even at the same depth.

`BrilliantRootComparison` now supplies **separate quality evidence** for
candidates with verified legal tactical compensation (`retainedOfferEvidence`).
Only those proved offers can bypass an independent quality rejection to request
this evidence. Plain increased-SEE-risk candidates retain their original quality
gates. No position, move, player, rating, or expected label is special-cased.

`GameAnalysisService`, `MoveAnalysisService`, the single-PV parser, and loss
statistics are unchanged. Non-Brilliant moves keep the previous classification,
including the existing BEST normalization. A Brilliant promotion keeps the
original independent evaluation/loss fields too: those fields describe ordinary
analysis, not the separate Brilliant comparison. There is no HTTP schema change.
The comparison result (depth, searches, root lines and quality) is available
internally and in the explicit benchmark below.

Final policy/calibration audit: [brilliant-calibration.md](brilliant-calibration.md).
Plain SEE candidates now also require an exact played root in their existing
MultiPV frame and cannot override contradictory/losing root quality with
optimistic independent scores. This is a rejection guard, not an extra re-search.

Candidate detection now precedes independent quality gates so a pessimistic
single-PV score cannot prevent discovery of a verified offer. This adds board/
SEE work for moves previously rejected early, **not** engine work for ordinary
moves without a verified offer. Existing SEE behavior and the retained-offer
**512-unit tactical budget** are unchanged.

## Bounded comparison

1. Request unrestricted MultiPV 3 from the **before-move position** at the
   requested depth. Require a completed, legal, exact frame.
2. If the played root is present and agrees with independent analysis, use this
   frame directly. Disagreement means a different best root or a difference
   greater than 0.02 in before points, played points, or points loss.
3. Otherwise make **one** targeted MultiPV search from that same position. Its
   `searchmoves` set contains all discovered roots plus the played move and the
   independent best move if legal and not already present (at most five roots,
   within the existing five-variation limit). Use depth `min(requested + 2, 20)` and search every selected root
   together, not as separately scored child positions. At depth 20 this is a
   restricted same-depth re-search, not an unbounded deepening loop.
4. Derive best/played points and loss only from one final completed frame. Never
   mix initial, targeted, before-position, or after-position scores. Keep the
   existing 0.02 quality, 0.45 position, rating/net-sacrifice, and 0.95
   alternative-winning gates.

An invalid initial frame is inconclusive without retry. An invalid targeted
frame is inconclusive without falling back to the earlier frame. No further
search is attempted. Ordinary classification is preserved. Engine failures,
timeouts and cancellation still propagate through existing review handling.

## MultiPV correctness

`RootMoveValidation` requires:

- The full requested number of roots (or all legal roots if fewer exist).
- Legal, distinct root UCIs, contiguous ranks, rank-one/bestmove agreement.
- One scored type per line: centipawns **or** mate; no missing/ambiguous scores.
- A common completed depth at least the requested depth.
- Scores consistent with rank order, including mate sign/distance.
- For a restricted search, exactly the selected roots, without substitutions.

The MultiPV parser invalidates a rank when later information at the same or
higher depth is a bound, unscored PV, or score without a PV. It never silently
uses an older exact rank to complete that frame. Invalid/incomplete frames return
an empty line list and are not cached. This corrects the demonstrated case where
a request for three variations could cache one line as a complete result.
Direct Brilliant evaluation also checks legal, distinct, scored, consistent
roots; production engine results additionally enforce requested depth/count.

Single-PV remains diagnostic input to ordinary analysis. Its existing behavior
of retaining earlier exact scores and their actual depths is unchanged; it is
not proof of completed common-root quality.

## Resources and cache

There are at most **two common-root engine requests per verified offer**: the
initial request plus one targeted request. Compared with the previous pipeline,
this adds up to two searches for an independently rejected offer, or up to one
for an offer that already requested MultiPV. A second identical comparison uses
the existing bounded cache and starts no processes.

Restricted root sets are validated before starting an engine, sorted, immutable,
and part of the cache key alongside FEN, depth and mode/count. They cannot collide
with unrestricted MultiPV or single-PV entries. No cache-size/TTL, queue, worker,
async-job, process-permit, cancellation or deadline limits are raised. All work
uses `StockfishService.runEngine`, including process registration, permit waits,
timeouts and native cleanup. Cancellation is checked between searches as well as
inside the engine lifecycle. A comparison can consume the remaining job deadline;
it never extends that deadline or retries a timed-out search.

## Measured Stockfish 19 results

Run from `backend/`:

```powershell
.\mvnw.cmd "-Dtest=BrilliantConsistencyBenchmark" test
```

The benchmark uses the inline ply-25 fixture, not personal or calibration PGNs.
It does **not** assert a particular classification or centipawn result. It checks
budgets, unchanged ordinary metrics, gate-derived promotions, and cached replay.
One local run (default engine threads/hash, fresh processes):

| Requested depth | Independent White before / after | Independent EP loss | Common-root depth | Best / played cp | Common EP loss | Final |
| ---: | --- | ---: | ---: | --- | ---: | --- |
| 15 | +932 / +769 | 0.038914380 | 17 | +940 / +891 | 0.010242245 | BRILLIANT |
| 20 | +955 / +998 | 0 | 20 | +1070 / +1070 | 0 | BRILLIANT |

At requested depth 15 the initial MultiPV 3 omitted `Rfe1`; the targeted search
included four roots and ranked it fourth, still within the unchanged quality
gate. At depth 20 the initial MultiPV best differed from single-PV's best; the
targeted three-root search ranked `Rfe1` first. Neither result is forced.

| Requested depth | Independent work (2 searches) | Common-root work (2 searches) |
| ---: | --- | --- |
| 15 | 155,890 nodes; 785 ms | 1,318,659 nodes; 2,061 ms |
| 20 | 785,675 nodes; 1,412 ms | 3,517,465 nodes; 4,469 ms |

Node counts sum each process's final reported cumulative `nodes` (not every
MultiPV line, which would overcount). Durations include startup/cleanup and are
machine/load dependent, not SLAs. The benchmark's replay verifies zero additional
processes. Ordinary requests without proved tactical evidence add zero root
searches. Deterministic tests cover both depths with passing and failing quality
evidence, incomplete/bound/illegal/duplicate output, cache separation,
cancellation, native cleanup, and unchanged ordinary metrics.

## Remaining limitations / blockers

- The public review request depth range remains **8–16**; depth 20 is exercised
  through the existing internal engine/service APIs. This change does not widen
  API limits.
- An engine's "exact" score means non-bound at that search depth, not objective
  chess truth or proof that the score is stable at greater depth.
- The final restricted set includes the initial top three, the played move and
  the legal independent best, not every legal root. An omitted alternative could improve with
  deeper search. There is intentionally no unlimited widening/deepening.
- The 0.02 disagreement tolerance, depth increment and existing expected-points
  sigmoid/0.95 winning threshold are heuristics, not Chess.com parity guarantees.
- Only conservative **mate-in-one** retained-offer proof, described in
  `brilliant-retained-offers.md`, reaches this re-search path. Material-regain
  evidence, longer tactics and plain SEE candidates keep the ordinary quality
  gates and do not gain it.
- Inconclusive output preserves ordinary classification; the public response
  does not expose full comparison diagnostics. More precise UI explanations
  would need a separately designed additive response field.

Protocol/API references: pinned
[Chesslib 1.3.7 Board](https://github.com/bhlangonijr/chesslib/blob/1.3.7/src/main/java/com/github/bhlangonijr/chesslib/Board.java)
and [Stockfish 19 UCI implementation](https://github.com/official-stockfish/Stockfish/blob/sf_19/src/uci.cpp).
Stockfish requires `searchmoves` to be the last option in the `go` command.
