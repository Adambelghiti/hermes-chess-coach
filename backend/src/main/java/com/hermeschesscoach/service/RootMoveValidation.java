package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Validation of a single completed MultiPV frame, never a mixture of search depths. */
final class RootMoveValidation {
    private RootMoveValidation() {}

    static Set<String> legalRoots(String fen) {
        try {
            Board board = new Board();
            board.loadFromFen(fen);
            return board.legalMoves().stream().map(Object::toString).collect(Collectors.toSet());
        } catch (RuntimeException invalid) {
            return Set.of();
        }
    }

    static boolean complete(String fen, MultiPvResponse result, int depth, int variations, List<String> restricted) {
        Set<String> legal = legalRoots(fen);
        int expected = restricted.isEmpty() ? Math.min(variations, legal.size()) : restricted.size();
        if (result == null || result.lines() == null || expected < 1 || expected > 5
                || result.lines().size() != expected || result.lines().getFirst() == null) return false;
        Set<String> roots = new HashSet<>();
        int commonDepth = result.lines().getFirst().depth();
        EngineLine previous = null;
        for (int i = 0; i < expected; i++) {
            EngineLine line = result.lines().get(i);
            if (line == null || line.rank() != i + 1 || line.depth() < depth || line.depth() != commonDepth
                    || line.moves() == null || line.moves().isEmpty()
                    || (line.centipawns() == null) == (line.mateIn() == null)
                    || (line.mateIn() != null && line.mateIn() == 0)) return false;
            String root = line.moves().getFirst();
            if (!legal.contains(root) || !roots.add(root)
                    || (!restricted.isEmpty() && !restricted.contains(root))) return false;
            if (previous != null && compare(previous, line) < 0) return false;
            previous = line;
        }
        return result.bestMove() != null && result.bestMove().equals(result.lines().getFirst().moves().getFirst());
    }

    private static int compare(EngineLine a, EngineLine b) {
        int aType = a.mateIn() == null ? 0 : a.mateIn() > 0 ? 1 : -1;
        int bType = b.mateIn() == null ? 0 : b.mateIn() > 0 ? 1 : -1;
        if (aType != bType) return Integer.compare(aType, bType);
        return aType == 0 ? Integer.compare(a.centipawns(), b.centipawns()) : Integer.compare(b.mateIn(), a.mateIn());
    }
}
