package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.AnalyzedMoveResponse;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.PlayedMove;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MoveCalibrationService {

    private final PgnParsingService pgnParsingService;
    private final GameAnalysisService gameAnalysisService;
    private final AdvancedMoveAnalysisService advancedMoveAnalysisService;

    public MoveCalibrationService(
            PgnParsingService pgnParsingService,
            GameAnalysisService gameAnalysisService,
            AdvancedMoveAnalysisService advancedMoveAnalysisService) {

        this.pgnParsingService = pgnParsingService;
        this.gameAnalysisService = gameAnalysisService;
        this.advancedMoveAnalysisService = advancedMoveAnalysisService;
    }

    public AnalyzedMoveResponse analyzePosition(
            String pgn, int ply, int depth) throws Exception {

        List<PlayedMove> moves =
                pgnParsingService.getPlayedMoves(pgn);

        if (ply < 1 || ply > moves.size()) {
            throw new IllegalArgumentException(
                    "Invalid move index: " + ply
            );
        }

        PlayedMove move = moves.get(ply - 1);

        MoveAnalysisResponse analysis =
                gameAnalysisService.analyzeMove(
                        move.beforeFen(),
                        move.afterFen(),
                        depth
                );

        return advancedMoveAnalysisService.analyzeAdvancedMove(
                move,
                analysis,
                depth
        );
    }
}