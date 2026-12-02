# Brilliant classification: audited policy and calibration

This is a **Chess.com-inspired heuristic**, not a reproduction of Chess.com's
private classifier or rating-dependent expected-points model. The published
[Chess.com definition](https://support.chess.com/en/articles/8572705-how-are-moves-classified-what-is-a-blunder-or-brilliant-etc)
describes a good piece sacrifice, near-best play, a non-bad resulting position,
no already-completely-winning alternative, and greater generosity for beginners.
It does not publish enough detail to derive our numeric constants or guarantee
label agreement.

## Audited decision pipeline

1. `SacrificeDetectionService` generates increased-SEE-risk candidates. Retained
   offers additionally need new compensation after **every** acceptance, absent
   before the played move: either a legal mate-in-one reply, or a safe material
   regain of at least 100 CP that is at least 100 CP better than the pre-move
   baseline. Moved offers compare origin and destination squares; unmoved offers
   keep the stricter identical-acceptance gate. The retained proof is job-local,
   two-ply and capped at **512 work units**. Mere capturability, pre-existing
   compensation, an unsafe regain, or a check without mate is insufficient.
2. Retained offers with verified **mate-in-one** evidence receive the bounded
   common-root comparison described in
   [brilliant-root-comparison.md](brilliant-root-comparison.md). Material-regain
   evidence is weaker, so those candidates keep the ordinary independent quality
   gates and MultiPV request. Plain SEE candidates do the same; they do not gain
   a targeted re-search.
3. `BrilliantMoveService` checks net material, finite/ranged quality, near-best
   play, position quality and completed legal alternatives. **Both paths now
   require a scored played root** and reject completed root evidence that says
   the move is inaccurate or leaves a bad position. Optimistic independent
   scores cannot override contradictory root evidence.
4. A winning alternative still vetoes Brilliant. Only a successful Brilliant
   decision takes priority over ordinary classification. A verified comparison
   can justify promotion despite a pessimistic independent classification;
   without that proof/evidence no such override occurs. On rejection/inconclusive
   evidence, ordinary classification and existing BEST normalization remain.
5. Original independent CP/EP loss fields and statistics are preserved even on
   Brilliant promotion. Separate Brilliant-quality diagnostics are internal and
   in benchmarks; there is no HTTP response-schema change.

Audit locations:

- `backend/src/main/java/com/hermeschesscoach/service/SacrificeDetectionService.java`
- `backend/src/main/java/com/hermeschesscoach/service/StaticExchangeService.java`
- `backend/src/main/java/com/hermeschesscoach/service/RetainedOfferSearch.java`
- `backend/src/main/java/com/hermeschesscoach/service/BrilliantRootComparison.java`
- `backend/src/main/java/com/hermeschesscoach/service/RootMoveValidation.java`
- `backend/src/main/java/com/hermeschesscoach/service/BrilliantMoveService.java`
- `backend/src/main/java/com/hermeschesscoach/service/AdvancedMoveAnalysisService.java`

### Unchanged thresholds

| Gate | Requirement |
| --- | --- |
| Quality loss | At most 0.02 expected points, inclusive |
| Resulting position | At least 0.45 expected points, inclusive |
| Already-winning alternative | Reject if any alternative has at least 0.95 expected points |
| Non-pawn offer | Piece value at least 300 |
| Net offered material | Largest qualifying offer minus positive immediate gain and any proved material regain |
| Minimum net sacrifice, rating below 1000 | 100 CP |
| Rating 1000–1599 | 150 CP |
| Rating 1600+ or unknown | 200 CP |

Expected points still use `sigmoid(cp / 400)`; mate scores map to 0/1. The
0.95 alternative threshold lies between +1177 and +1178 CP under this model.
Ratings affect the minimum sacrifice, **not** this sigmoid. Piece values and
material gains are multiples of 100, so the 150 and 200 thresholds are currently
effectively equivalent for actual material/SEE evidence. They remain unchanged.
Unknown/unusable PGN ratings are handled conservatively by the existing parser.
The ordinary EXCELLENT cutoff is strictly below 0.02; a separately proven
Brilliant can qualify at exactly 0.02. Tests cover these boundaries explicitly.

## Demonstrated fixes, not recall tuning

Three deterministic regressions failed before the change:

- A legal rook exchange offer with optimistic independent quality was accepted
  even when completed MultiPV scored the played move -800 CP and an alternative
  +50 CP. It is now rejected. Even a near-best root is rejected if its absolute
  resulting quality is below 0.45.
- A legal SEE offer could be accepted when the played move was absent from the
  root frame. Missing evidence is now inconclusive/rejected, not an inferred
  score. Plain SEE candidates do not get extra searches to rescue this case.
- NaN quality bypassed ordered comparisons and could yield Brilliant. Non-finite
  or out-of-range expected-points evidence now fails closed.

These are reproducible **policy false positives**, not additional externally
labeled Chess.com games. No threshold was loosened, no search budget was raised,
and no production position/move/player exception was added. The older
already-winning unit fixture was corrected to use properly ordered root scores
and now asserts the specific winning-alternative veto, rather than accidentally
passing because an invalid frame was rejected.

## Real-game labeled sample

The local, untracked `examples/calibration/cases.csv` provides **three supplied
labels**, two positive and one negative. Labels are accepted as supplied; the
private Chess.com review/classifier was not queried to independently revalidate
them. No PGNs, user identities, or copies of the manifest are committed here.
Only the anonymous case IDs and requested move indices/results are reported.

Stockfish 19, fresh benchmark process/cache for each requested depth:

| Case | Ply / move | Supplied label | Depth 15 final | Depth 20 final |
| --- | --- | --- | --- | --- |
| game01 | 25 / Rfe1 | BRILLIANT | BRILLIANT (TP) | BRILLIANT (TP) |
| game02 | 42 / Ke7 | BRILLIANT | GOOD (FN) | GOOD (FN) |
| game03 | 15 / Rg1 | NOT_BRILLIANT | GOOD (TN) | GOOD (TN) |

At **each** depth: **TP=1, FP=0, TN=1, FN=1**.

- Precision: **100%** (1/1 predicted positive).
- Recall: **50%** (1/2 supplied positives).
- Observed false-positive rate: **0%** (0/1 supplied negative).
- Sample accuracy: **66.67%** (2/3).

These are development/calibration results, **not general accuracy**. The three
cases are not a random or held-out set; Rfe1 was used during development. There
is only one negative, so zero observed false positives provides little assurance
about false-positive frequency elsewhere. Repeating the same cases at two depths
does not turn them into six independent labels. Constructed controls below are
never merged into these precision/recall counts. More externally confirmed,
appropriately consented positive/negative cases across motifs and ratings are
needed before claiming general precision or recall.

### Remaining false negative

For game02/Ke7, candidate detection returns no piece offer at either depth.
Independent after-points are about 0.1074 at depth 15 and 0.0891 at depth 20,
also below the 0.45 policy minimum. EP loss is 0.0210 / 0.0247 respectively.
No sound retained-offer proof exists in the current bounded search to justify
replacing that evidence. This remains a mismatch with the supplied label; neither
the label nor thresholds were altered to make the benchmark pass. Label
provenance and broader tactical/rating models would be needed to resolve it.

## Coverage beyond the three labels

`BrilliantPolicyCalibrationTest` uses anonymous legal analytical positions and
**controlled engine evidence** to test the contract, not label accuracy. It
covers direct queen offers, indirect clearance offers, unsound sacrifices,
root contradictions/missing evidence, already-winning alternatives, net material
subtraction, rating boundaries/unknown rating, quality boundaries, and
classification priority. Acceptance sequences are replayed legally and mate is
verified by check plus absence of evasions. Existing retained-offer tests cover
Rfe1, blocked Qxh5, unrelated moves, pre-existing compensation, a second safe
acceptance, Black-side symmetry, cancellation, budget exhaustion and undo safety.
New deterministic tests cover a moved-piece retained offer, a new safe material
regain, a pre-existing regain, whole-offer recovery, largest-single-offer
arithmetic for simultaneous offers, immediate-gain subtraction, and a
material-regain candidate through the full analysis pipeline.

Separate live-engine analytical observations at depth 15:

| Analytical control | Actual final | Evidence / reason |
| --- | --- | --- |
| Direct smothered-mate queen offer | BEST, not Brilliant | Legal acceptance leads to mate; another move is already winning |
| Indirect knight-clearance/bishop offer | EXCELLENT, not Brilliant | Candidate exists; played root missing from final top three |
| Unsound queen offer | BLUNDER | After-position favors opponent by +707 CP; EP loss about 0.362 |
| Extra-queen already-winning control | BEST, not Brilliant | Winning-alternative veto |
| Unrelated move with pre-existing compensation | MISTAKE, not Brilliant | No newly justified offer |
| Net-100 rook exchange, rating 800 | EXCELLENT, not Brilliant | Played root missing; no speculative promotion |
| Same exchange, rating 2400 | EXCELLENT, not Brilliant | Insufficient net sacrifice |

The deterministic positive controls show that direct/indirect offers **can**
qualify when reliable quality and alternatives satisfy the gates. Their live
rejections above are not counted as false negatives against Chess.com: there
are no externally confirmed labels for these constructed positions. A sound
tactic is not sufficient by itself for this policy's Brilliant category.

## Work, compatibility and reproducibility

The production fix adds **zero engine calls/nodes**: it inspects existing root
scores. SEE, the 512-unit retained budget, up-to-two common-root requests, the
five-root limit, depth cap 20, native process permits, queue/worker budgets,
async jobs, cancellation checkpoints, cache keys/TTL/capacity and deadlines are
unchanged. Strict played-root rejection may reduce recall for plain SEE offers
outside the top three; this is an intentional precision/evidence constraint.

Each manifest benchmark started **8 engine processes**: 4 for game01 (2 single-PV
plus 2 common-root), 2 each for game02/game03. Whole case elapsed times were
approximately 2.9 / 1.1 / 0.7 seconds at depth 15, and 6.1 / 2.0 / 2.2 seconds at
depth 20. Timings include startup and are machine-dependent, not service SLAs.

Rfe1's common-root work remained 1,318,659 nodes (about 2.06 s, requested 15,
refined to 17) and 3,517,465 nodes (about 4.5–4.7 s, requested/refined 20). Its final
best/played scores were +940/+891 and +1070/+1070; EP losses were 0.010242 and
0. Cached replay starts no new processes. The analytical controls add zero or
one existing unrestricted MultiPV request each; the repeated higher-rating
exchange reused cached positions/root output and started no processes.

Run from `backend/` in PowerShell:

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd "-Dtest=BrilliantCalibrationBenchmark" "-Dcalibration.depth=15" test
.\mvnw.cmd "-Dtest=BrilliantCalibrationBenchmark" "-Dcalibration.depth=20" test
.\mvnw.cmd "-Dtest=BrilliantConsistencyBenchmark" test
```

The manifest benchmark is read-only and opt-in; private inputs stay untracked.
Final verification: **336 Maven tests, zero failures/errors/skips**, plus both
manifest depths (one benchmark test each) and the two live consistency/control
benchmark tests passed. The full suite includes 22 new policy-control test
executions and four metric tests; opt-in benchmark tests are reported separately.
Its success means the benchmark ran, not that every supplied label matched.
The consistency benchmark checks work limits/cache replay and derives labels
from gates without prescribing a live Brilliant result. Metric tests handle
zero denominators as **N/A**, not a misleading 0%/100%, and precision does not
depend on the presence of actual negatives. No API request/response fields,
HTTP status contracts, or public depth limits (8–16) changed; depth 20 uses the
existing internal service APIs.

## Still not solved

SEE is a same-square material heuristic, not full tactical search. Retained
proofs cover new mate in one and one safe new material regain after acceptance;
changed acceptance sets for unmoved pieces, longer tactics and positional
compensation remain out of scope. Finite MultiPV root selection/depth and
independent search instability remain. The EP sigmoid is not
rating/phase/time-control calibrated; rating thresholds and winning gates are
heuristic. Multiple simultaneous offers use the largest single offer (only one
can be captured), immediate gain is subtracted once, and proved regain is
deducted from that offer; slower or multi-stage recoveries remain approximate.
Direct/indirect externally labeled coverage is missing, and the small sample
still has one unresolved positive mismatch. "Finalized" here means an audited,
bounded, regression-tested policy baseline—not established Chess.com parity.
