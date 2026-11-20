package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.hermeschesscoach.service.RetainedOfferDetectionTest.BEFORE;
import static org.junit.jupiter.api.Assertions.*;

class RootMoveValidationTest {
    private EngineLine line(int rank, int depth, String root, Integer cp, Integer mate) {
        return new EngineLine(rank, depth, cp, mate, List.of(root));
    }

    private boolean valid(EngineLine... lines) {
        return RootMoveValidation.complete(BEFORE, new MultiPvResponse("f1e1", List.of(lines)), 15, 3, List.of());
    }

    @Test
    void rejectsIllegalDuplicateShallowMissingAndMixedDepthRoots() {
        var first = line(1, 15, "f1e1", 900, null);
        var second = line(2, 15, "h5f7", 890, null);
        assertTrue(valid(first, second, line(3, 15, "a1d1", 880, null)));
        assertFalse(valid(first, second));
        assertFalse(valid(first, second, line(3, 14, "a1d1", 880, null)));
        assertFalse(valid(first, second, line(3, 16, "a1d1", 880, null)));
        assertFalse(valid(first, second, line(3, 15, "c5h5", 880, null)));
        assertFalse(valid(first, second, line(3, 15, "f1e1", 880, null)));
        assertFalse(valid(first, second, line(2, 15, "a1d1", 880, null)));
    }

    @Test
    void rejectsMissingOrAmbiguousScoresBadRankingAndWrongBestMove() {
        var first = line(1, 15, "f1e1", 900, null);
        var second = line(2, 15, "h5f7", 890, null);
        assertFalse(valid(first, second, line(3, 15, "a1d1", null, null)));
        assertFalse(valid(first, second, line(3, 15, "a1d1", 880, 2)));
        assertFalse(valid(first, second, line(3, 15, "a1d1", 980, null)));
        assertFalse(valid(first, second, line(3, 15, "a1d1", null, 2)));
        var response = new MultiPvResponse("h5f7", List.of(first, second, line(3, 15, "a1d1", 880, null)));
        assertFalse(RootMoveValidation.complete(BEFORE, response, 15, 3, List.of()));
    }

    @Test
    void nullFramesAndNullLinesFailClosed() {
        assertFalse(RootMoveValidation.complete(BEFORE, null, 15, 3, List.of()));
        assertFalse(RootMoveValidation.complete(BEFORE, new MultiPvResponse("f1e1", null), 15, 3, List.of()));
        assertFalse(RootMoveValidation.complete(BEFORE, new MultiPvResponse("f1e1", java.util.Arrays.asList(
                null, line(2, 15, "h5f7", 890, null), line(3, 15, "a1d1", 880, null))), 15, 3, List.of()));
    }

    @Test
    void ranksMatesBySignAndDistanceAndRejectsForeignRestrictedRoot() {
        var roots = List.of(line(1, 15, "f1e1", null, 2), line(2, 15, "h5f7", null, 4),
                line(3, 15, "a1d1", 5000, null));
        assertTrue(valid(roots.toArray(EngineLine[]::new)));
        assertFalse(RootMoveValidation.complete(BEFORE, new MultiPvResponse("f1e1", roots), 15, 3,
                List.of("f1e1", "h5f7", "c4b3")));
        assertTrue(valid(line(1, 15, "f1e1", 0, null), line(2, 15, "h5f7", null, -5),
                line(3, 15, "a1d1", null, -2)));
    }
}
