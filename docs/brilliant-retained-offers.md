# Brilliant detection: retained piece offers

The original SEE algorithm and increased-risk candidate path are unchanged.
An additional, deliberately conservative path recognizes a piece that was
already hanging when the played move creates **new compensation after
acceptance**. Two kinds of compensation are proved: mate in one, or a safe
material regain worth at least a pawn that did not exist before the move. This
is candidate evidence, not an automatic BRILLIANT label.

The path covers both unmoved offers and a piece that moved to the offered
square. For a moved piece, the proof compares the piece's origin before the move
with its destination after the move. For an unmoved piece, the acceptance
choices must be identical before and after. The pre-move comparison gives the
opponent a hypothetical turn and clears en passant, as in the existing SEE
comparison. It rejects a pre-move comparison with the opponent's king already in
check.

## Proof requirements

For **every** legal acceptance, before the played move there must be no legal
mate-in-one reply after that acceptance. This negative proof searches all legal
replies. After the played move, the same acceptance must yield either:

1. A legal mating reply. Replies can move to any square; they are not restricted
   to recapturing the accepting piece. A reply is mate only if it checks the
   opponent and leaves no legal evasion. Check alone, stalemate, or a
   geometrically plausible but illegal move is not sufficient.
2. A safe material regain. The side to move after the acceptance must be able to
   win at least **100 CP** by SEE on some occupied target, and that regain must
   exceed the best pre-move regain for the same acceptance by at least **100 CP**.
   Pre-existing captures, unsafe exchanges, and a regain that merely restores the
   whole offer do not count. If the regain recovers the full offered value, no
   sacrifice candidate is produced.

If any acceptance cannot be proved, or the acceptance choices differ between
positions for an unmoved piece, the retained-offer path returns no candidate.
Ordinary SEE candidates remain independent of this path.

The candidate keeps the actual `beforeRisk` and `afterRisk`; they need not
differ. Mate evidence leaves `sacrificeValue` at the retained offered gain
(`afterRisk`). Material-regain evidence reduces it by the guaranteed regain, and
the net value is the minimum regain across all acceptances; a net value of zero
produces no candidate. Its immutable `retainedOfferEvidence` lists each
acceptance, one verified mating reply or `null`, and the proved `regainedMaterial`
in centipawns. Existing increased-risk candidates have an empty evidence list.
The original seven-argument candidate constructor remains available. No review
HTTP response shape has changed: candidates are internal; `brilliantDetails`
retains its existing fields.

## Verified example

For `13.Rfe1` at ply 25 in the audited game:

| Candidate | Before SEE risk | After SEE risk | Offered value | Acceptance | New mating reply |
| --- | ---: | ---: | ---: | --- | --- |
| White bishop c4, unmoved | 300 | 300 | 300 | `c5c4` (`...Qxc4`) | `h5e8` (`Qe8#`) |

The queen on h5 is **not** a candidate: the d5 pawn still blocks `...Qxh5`.
Neither the rook on e1 nor the later game continuation is used as sacrifice
evidence. Tests use an inline PGN fixture, not files in `examples/calibration/`.
A color-reflected position verifies the same proof for Black.

Two deterministic extensions are covered separately:

- **Moved-piece mate.** From `6k1/5ppp/8/8/1p2b3/2N5/8/K3R3 w - - 0 1`, after
  `Nc3-d5` the knight is offered on d5. `...Bxd5` vacates e4 and allows `Re8#`.
  The proof compares the knight's origin c3 with its destination d5.
- **Material regain.** From `7k/p7/8/8/2Bq4/8/N7/RK6 w - - 0 1`, after
  `Na2-c1` the c4 bishop remains offered. `...Qxc4` is answered by `Rxa7`,
  a safe 100 CP regain that did not exist before the move, so the 300 CP offer
  becomes a 200 CP net sacrifice. A black rook on a7 raises the regain to the
  whole offer and removes the candidate.

## Resource and cancellation behavior

- Two-ply search only: opponent acceptance, then the player's mating reply;
  legal evasion generation verifies mate. There is no recursive game-tree search.
- A fixed **512 work-unit budget per played move** is shared across retained
  pieces. Each move application and each legal-move generation costs one unit.
  This bounds the added work, not the pre-existing SEE computation, and is not
  a wall-clock guarantee. Move ordering is deterministic (lexicographic UCI).
- Exhaustion fails closed for the current/unproved candidates; no partial
  acceptance certificate is returned. Previously completed proofs and ordinary
  SEE candidates remain valid.
- Job cancellation/thread interruption is checked on entry, during the piece
  scan, before each search operation, and after legal-move generation.
  `InterruptedException` propagates to existing review cancellation handling;
  applied search moves are undone in `finally` blocks.
- No extra engine searches, processes, threads, timers, or external I/O are
  introduced. Existing worker, queue, process, deadline and MultiPV limits stay
  unchanged.

## Remaining limitations

This improvement does **not** detect longer mating sequences, non-mating checks
that win material, positional compensation, reduced-but-positive SEE risk, pawn
offers, or changed acceptance sets for unmoved pieces. Material regain is
limited to one safe SEE capture worth at least 100 CP and at least 100 CP better
than the pre-move baseline; slower or positional recovery is out of scope. Its
all-acceptances requirement can deliberately miss valid sacrifices. The
hypothetical pre-move opponent turn is a counterfactual comparison, not a legal
continuation of the actual game.

Quality, rating, net-material and alternative-winning thresholds are not relaxed.
The original Stockfish 19 depth-15 scores (+932 before, +769 after from White's
perspective) still give about 0.0389 independent expected-points loss. Verified
offers now receive a separate bounded [common-root comparison](brilliant-root-comparison.md)
before that independent quality result can veto Brilliant detection. The
original scores/loss statistics remain unchanged. See that document for live
depth-15/20 results and additional engine-work measurements.

Expected points still use a rating-independent sigmoid, before/after engine
searches can disagree, and winning-position thresholds remain heuristic. MultiPV
validation is now strict; finite root selection/depth still limit certainty.
Chess.com label parity is not guaranteed.

Run `.\mvnw.cmd clean test` from `backend/` in PowerShell. The new
`RetainedOfferDetectionTest`, `RetainedOfferSearchTest`, and
`RetainedOfferAnalysisTest` are deterministic and need no engine, network,
wall-clock sleeps, or calibration files.

Implementation uses the pinned
[Chesslib 1.3.7 Board API](https://github.com/bhlangonijr/chesslib/blob/1.3.7/src/main/java/com/github/bhlangonijr/chesslib/Board.java).
Moves are sourced from `legalMoves()` before applying `doMove`: `doMove` alone
does not verify piece movement geometry.
