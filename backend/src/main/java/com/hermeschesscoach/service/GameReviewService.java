package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.AnalyzedMoveResponse;
import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.PlayedMove;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class GameReviewService {

    private final PgnParsingService pgnParsingService;
    private final StockfishService stockfishService;
    private final GameAnalysisService gameAnalysisService;
    private final AdvancedMoveAnalysisService advancedMoveAnalysisService;

    public GameReviewService(
            PgnParsingService pgnParsingService,
            StockfishService stockfishService,
            GameAnalysisService gameAnalysisService,
            AdvancedMoveAnalysisService advancedMoveAnalysisService) {

        this.pgnParsingService = pgnParsingService;
        this.stockfishService = stockfishService;
        this.gameAnalysisService = gameAnalysisService;
        this.advancedMoveAnalysisService = advancedMoveAnalysisService;
    }

    public GameAnalysisResponse analyzeGame(
            String pgn, int depth) throws Exception {

        List<PlayedMove> playedMoves =
                pgnParsingService.getPlayedMoves(pgn);

        List<String> positions = new ArrayList<>();

        // Build the complete position history.
        if (playedMoves.isEmpty()) {

            positions.addAll(
                    pgnParsingService.getPositionHistory(pgn)
            );

            return new GameAnalysisResponse(
                    0,
                    List.copyOf(positions),
                    List.of()
            );
        }

        positions.add(playedMoves.getFirst().beforeFen());

        for (PlayedMove move : playedMoves) {
            positions.add(move.afterFen());
        }

        // Evaluate every position once.
        List<StockfishEvaluationResponse> evaluations =
                new ArrayList<>();

        for (String fen : positions) {
            evaluations.add(
                    stockfishService.evaluate(fen, depth)
            );
        }

        List<AnalyzedMoveResponse> moves = new ArrayList<>();

        // Analyze and classify every played move.
        for (int i = 0; i < playedMoves.size(); i++) {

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
                List.copyOf(moves)
        );
    }
}