# Brilliant detection: retained piece offers

The original SEE algorithm and increased-risk candidate path are unchanged.
An additional, deliberately conservative path recognizes a piece that was
already hanging when the played move creates **new mate-in-one compensation
after acceptance**. This is candidate evidence, not an automatic BRILLIANT label.

## Proof requirements

`SacrificeDetectionService` considers an unmoved non-pawn piece only when its
opponent capture gain is positive and identical before and after the move.
`RetainedOfferSearch` then compares the same legal capture choices on that
piece's square in both positions. The pre-move comparison gives the opponent a
hypothetical turn and clears en passant, as in the existing SEE comparison.
It rejects a pre-move comparison with the opponent's king already in check.

For **every** legal acceptance:

1. Before the played move, there must be no legal mate-in-one reply after that
   acceptance. This negative proof searches all legal replies.
2. After the played move, there must be a legal mating reply. Replies can move
   to any square; they are not restricted to recapturing the accepting piece.
3. A reply is mate only if it checks the opponent and leaves no legal evasion.
   Check alone, stalemate, or a geometrically plausible but illegal move is not
   sufficient.

If any acceptance cannot be proved poisoned, or the acceptance choices differ
between positions, the retained-offer path returns no candidate. Ordinary SEE
candidates remain independent of this path.

The candidate keeps the actual `beforeRisk` and `afterRisk`; they need not
differ. Its `sacrificeValue` is the retained offered gain (`afterRisk`), rather
than a risk delta. Its immutable `retainedOfferEvidence` lists each acceptance
and one verified mating reply in UCI notation. Existing increased-risk candidates
have an empty evidence list. The original seven-argument candidate constructor
remains available. No review HTTP response shape has changed: candidates are
internal; `brilliantDetails` retains its existing fields.

## Verified example

For `13.Rfe1` at ply 25 in the audited game:

| Candidate | Before SEE risk | After SEE risk | Offered value | Acceptance | New mating reply |
| --- | ---: | ---: | ---: | --- | --- |
| White bishop c4, unmoved | 300 | 300 | 300 | `c5c4` (`...Qxc4`) | `h5e8` (`Qe8#`) |

The queen on h5 is **not** a candidate: the d5 pawn still blocks `...Qxh5`.
Neither the rook on e1 nor the later game continuation is used as sacrifice
evidence. Tests use an inline PGN fixture, not files in `examples/calibration/`.
A color-reflected position verifies the same proof for Black.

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

This first improvement does **not** detect longer mating sequences, non-mating
checks that win material, positional compensation, moved-piece retained offers,
reduced-but-positive SEE risk, pawn offers, or changed acceptance sets. Its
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
