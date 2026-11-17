package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.GameAnalysisResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class GameReviewService {

    private final PgnParsingService pgnParsingService;
    private final StockfishService stockfishService;
    private final GameAnalysisService gameAnalysisService;

    public GameReviewService(
            PgnParsingService pgnParsingService,
            StockfishService stockfishService,
            GameAnalysisService gameAnalysisService) {

        this.pgnParsingService = pgnParsingService;
        this.stockfishService = stockfishService;
        this.gameAnalysisService = gameAnalysisService;
    }

    public GameAnalysisResponse analyzeGame(
            String pgn, int depth) throws Exception {

        // Generate the complete position history.
        List<String> positions =
                pgnParsingService.getPositionHistory(pgn);

        List<StockfishEvaluationResponse> evaluations =
                new ArrayList<>();

        // Evaluate each position only once.
        for (String fen : positions) {

            StockfishEvaluationResponse evaluation =
                    stockfishService.evaluate(fen, depth);

            evaluations.add(evaluation);
        }

        List<MoveAnalysisResponse> moves =
                new ArrayList<>();

        // Compare consecutive position evaluations.
        for (int i = 0; i < evaluations.size() - 1; i++) {

            StockfishEvaluationResponse before =
                    evaluations.get(i);

            StockfishEvaluationResponse after =
                    evaluations.get(i+1);

            MoveAnalysisResponse analysis =
                    gameAnalysisService.analyzeEvaluations(
                            before, after
                    );

            moves.add(analysis);
        }

        // Return the complete game analysis.
        return new GameAnalysisResponse(
                moves.size(),
        positions,
                moves
        );
    }
}