package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GameStatisticsServiceTest {

    private final GameStatisticsService service = new GameStatisticsService();

    @Test
    void shouldAggregateFinalClassificationsAndLossesByActualSide() {
        GameStatisticsResponse result = service.summarize(List.of(
                move("BLACK", analysis(90, 0.3, MoveClassification.BLUNDER)),
                move("WHITE", analysis(10, 0.01, MoveClassification.BRILLIANT)),
                move("WHITE", analysis(30, 0.03, MoveClassification.GOOD))
        ));

        PlayerStatisticsResponse white = result.white();
        assertEquals("WHITE", white.color());
        assertEquals("Same player", white.playerName());
        assertEquals(1500, white.playerRating());
        assertEquals(2, white.moveCount());
        assertEquals(2, white.centipawnLossCount());
        assertEquals(2, white.expectedPointsLossCount());
        assertEquals(20.0, white.averageCentipawnLoss());
        assertEquals(0.02, white.averageExpectedPointsLoss(), 1e-12);
        assertEquals(1, white.classificationCounts().get(MoveClassification.BRILLIANT));
        assertEquals(1, white.classificationCounts().get(MoveClassification.GOOD));
        assertEquals(0, white.classificationCounts().get(MoveClassification.BLUNDER));
        assertEquals(1, result.black().moveCount());
        assertEquals(90.0, result.black().averageCentipawnLoss());
        assertEquals(0.3, result.black().averageExpectedPointsLoss(), 1e-12);
        assertEquals(1, result.black().classificationCounts().get(MoveClassification.BLUNDER));
    }

    @Test
    void shouldNotTreatMissingAnalysesOrLossesAsZero() {
        GameStatisticsResponse result = service.summarize(List.of(
                move("WHITE", null),
                move("WHITE", analysis(null, 0.4, MoveClassification.MISTAKE)),
                move("WHITE", analysis(60, 0.2, null))
        ));

        PlayerStatisticsResponse white = result.white();
        assertEquals(3, white.moveCount());
        assertEquals(1, white.centipawnLossCount());
        assertEquals(2, white.expectedPointsLossCount());
        assertEquals(60.0, white.averageCentipawnLoss());
        assertEquals(0.3, white.averageExpectedPointsLoss(), 1e-12);
        assertEquals(1, white.classificationCounts().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void shouldIncludeMateLossOnlyInExpectedPointsAverage() {
        MoveAnalysisResponse mate = new MoveAnalysisResponse(
                "e2e4", null, null, 3, 2, null,
                1.0, 0.0, 1.0, MoveClassification.BLUNDER);
        PlayerStatisticsResponse white = service.summarize(List.of(
                move("WHITE", mate),
                move("WHITE", analysis(40, 0.0, MoveClassification.BEST))
        )).white();

        assertEquals(2, white.moveCount());
        assertEquals(1, white.centipawnLossCount());
        assertEquals(40.0, white.averageCentipawnLoss());
        assertEquals(2, white.expectedPointsLossCount());
        assertEquals(0.5, white.averageExpectedPointsLoss());
    }

    @Test
    void shouldReturnBothSidesWithNoInventedAveragesForEmptyGame() {
        GameStatisticsResponse result = service.summarize(List.of());
        for (PlayerStatisticsResponse side : List.of(result.white(), result.black())) {
            assertEquals(0, side.moveCount());
            assertNull(side.playerName());
            assertNull(side.playerRating());
            assertEquals(0, side.centipawnLossCount());
            assertEquals(0, side.expectedPointsLossCount());
            assertNull(side.averageCentipawnLoss());
            assertNull(side.averageExpectedPointsLoss());
            assertEquals(MoveClassification.values().length, side.classificationCounts().size());
            assertTrue(side.classificationCounts().values().stream().allMatch(count -> count == 0));
        }
    }

    @Test
    void shouldKeepClassificationCountsImmutableAndIndependentBetweenReviews() {
        PlayerStatisticsResponse first = service.summarize(List.of(
                move("WHITE", analysis(0, 0.0, MoveClassification.BEST))
        )).white();
        assertThrows(UnsupportedOperationException.class,
                () -> first.classificationCounts().put(MoveClassification.BEST, 99));
        assertEquals(0, service.summarize(List.of()).white().classificationCounts().get(MoveClassification.BEST));
    }

    private AnalyzedMoveResponse move(String color, MoveAnalysisResponse analysis) {
        return new AnalyzedMoveResponse(new PlayedMove(
                1, 1, color, "Same player", 1500,
                "e2e4", "e4", "before", "after"), analysis);
    }

    private MoveAnalysisResponse analysis(Integer cpl, double epl, MoveClassification classification) {
        return new MoveAnalysisResponse("e2e4", 0, 0, null, null,
                cpl, 0.5, 0.5 - epl, epl, classification);
    }
}
