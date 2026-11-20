package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.AnalyzedMoveResponse;
import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

@Service
public class GameReviewService {

    private final PgnParsingService pgnParsingService;
    private final StockfishService stockfishService;
    private final GameAnalysisService gameAnalysisService;
    private final AdvancedMoveAnalysisService advancedMoveAnalysisService;
    private final GameStatisticsService gameStatisticsService;

    public GameReviewService(
            PgnParsingService pgnParsingService,
            StockfishService stockfishService,
            GameAnalysisService gameAnalysisService,
            AdvancedMoveAnalysisService advancedMoveAnalysisService,
            GameStatisticsService gameStatisticsService) {

        this.pgnParsingService = pgnParsingService;
        this.stockfishService = stockfishService;
        this.gameAnalysisService = gameAnalysisService;
        this.advancedMoveAnalysisService = advancedMoveAnalysisService;
        this.gameStatisticsService = gameStatisticsService;
    }

    public GameAnalysisResponse analyzeGame(
            String pgn, int depth) throws Exception {

        ReviewExecution.checkpoint();
        List<PlayedMove> playedMoves =
                pgnParsingService.getPlayedMoves(pgn);
        ReviewExecution.checkpoint();

        List<String> positions = new ArrayList<>();

        // Build the complete position history.
        if (playedMoves.isEmpty()) {

            positions.addAll(
                    pgnParsingService.getPositionHistory(pgn)
            );

            return new GameAnalysisResponse(
                    0,
                    List.copyOf(positions),
                    List.of(),
                    gameStatisticsService.summarize(List.of())
            );
        }

        positions.add(playedMoves.getFirst().beforeFen());

        for (PlayedMove move : playedMoves) {
            positions.add(move.afterFen());
        }

        // Evaluate every position once.
        List<StockfishEvaluationResponse> evaluations =
                new ArrayList<>();
        Map<String, StockfishEvaluationResponse> byPosition = new HashMap<>();

        for (String fen : positions) {
            ReviewExecution.checkpoint();
            if (!byPosition.containsKey(fen)) {
                byPosition.put(fen, stockfishService.evaluate(fen, depth));
            }
            evaluations.add(byPosition.get(fen));
        }

        List<AnalyzedMoveResponse> moves = new ArrayList<>();

        // Analyze and classify every played move.
        for (int i = 0; i < playedMoves.size(); i++) {
            ReviewExecution.checkpoint();

            // Keep the played move, but do not invent a loss or classification
            // when either position has no usable engine score.
            if (!hasScore(evaluations.get(i)) || !hasScore(evaluations.get(i + 1))) {
                moves.add(new AnalyzedMoveResponse(playedMoves.get(i), null));
                continue;
            }

            MoveAnalysisResponse analysis =
                    gameAnalysisService.analyzeEvaluations(
                            evaluations.get(i),
                            evaluations.get(i + 1)
                    );

            AnalyzedMoveResponse analyzedMove =
                    advancedMoveAnalysisService.analyzeAdvancedMove(
                            playedMoves.get(i),
                            analysis,
                            depth
                    );

            moves.add(analyzedMove);
        }

        return new GameAnalysisResponse(
                moves.size(),
                List.copyOf(positions),
                List.copyOf(moves),
                gameStatisticsService.summarize(moves)
        );
    }

    private boolean hasScore(StockfishEvaluationResponse evaluation) {
        return evaluation != null
                && (evaluation.centipawns() != null || evaluation.mateIn() != null);
    }
}
