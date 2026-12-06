package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Piece;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.Square;
import com.github.bhlangonijr.chesslib.move.Move;
import com.hermeschesscoach.dto.MoveAnalysisResponse;
import com.hermeschesscoach.dto.PracticeGameResponse;
import com.hermeschesscoach.dto.PracticePlayedMove;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;
import com.hermeschesscoach.model.MoveClassification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Unrated practice games against Stockfish at an approximate rating strength.
 * The player's moves are evaluated live, which is safe because nothing here is
 * connected to a rated Chess.com game.
 */
@Service
public class PracticeGameService {

    private static final int MIN_RATING = 400;
    private static final int MAX_RATING = 2800;
    private static final int MAX_GAMES = 100;

    private final CoachEngine engine;
    private final GameAnalysisService analysisService;
    private final int analysisDepth;
    private final Map<String, Game> games = new LinkedHashMap<>();

    @Autowired
    public PracticeGameService(
            CoachEngine engine,
            GameAnalysisService analysisService,
            @Value("${coach.practice.analysis-depth:12}") int analysisDepth) {
        if (analysisDepth < 1 || analysisDepth > 20) {
            throw new IllegalArgumentException("Practice analysis depth must be 1–20");
        }
        this.engine = engine;
        this.analysisService = analysisService;
        this.analysisDepth = analysisDepth;
    }

    public synchronized PracticeGameResponse start(Integer rating, String color) {
        return start(CoachOwner.DEFAULT, rating, color);
    }

    public synchronized PracticeGameResponse start(String owner, Integer rating, String color) {
        String normalizedOwner = CoachOwner.normalize(owner);
        int resolvedRating = rating == null ? 1200 : rating;
        if (resolvedRating < MIN_RATING || resolvedRating > MAX_RATING) {
            throw new IllegalArgumentException("Practice rating must be between 400 and 2800");
        }
        Side player = parseColor(color);
        Game game = new Game(UUID.randomUUID().toString(), player, resolvedRating);
        games.put(key(normalizedOwner, game.id), game);
        while (games.size() > MAX_GAMES) {
            games.remove(games.keySet().iterator().next());
        }

        if (player == Side.BLACK) {
            engineReply(game);
        }
        return snapshot(game, "New game. You are " + (player == Side.WHITE ? "White" : "Black") + ".");
    }

    public synchronized PracticeGameResponse play(String id, String uci) {
        return play(CoachOwner.DEFAULT, id, uci);
    }

    public synchronized PracticeGameResponse play(String owner, String id, String uci) {
        Game game = require(owner, id);
        if (!"ACTIVE".equals(game.status)) {
            throw new IllegalArgumentException("This practice game is finished");
        }
        if (game.board.getSideToMove() != game.playerColor) {
            throw new IllegalArgumentException("It is not your turn");
        }

        String normalized = normalizeUci(uci);
        Move move = legalMove(game.board, normalized);
        String beforeFen = game.board.getFen();
        String piece = pieceName(game.board, move.getFrom());
        int moveNumber = game.board.getMoveCounter();
        String color = game.board.getSideToMove().name();

        game.board.doMove(move);
        String afterFen = game.board.getFen();

        MoveAnalysisResponse analysis = analyze(beforeFen, afterFen);
        String comment = comment(analysis);
        game.moves.add(new PracticePlayedMove(
                game.moves.size() + 1,
                moveNumber,
                color,
                normalized,
                analysis == null || analysis.classification() == null
                        ? null : analysis.classification().name(),
                analysis == null ? null : analysis.centipawnLoss(),
                analysis == null ? null : analysis.bestMove(),
                comment));

        updateStatus(game);
        if ("ACTIVE".equals(game.status)) {
            engineReply(game);
        }
        return snapshot(game, comment);
    }

    public synchronized PracticeGameResponse resign(String id) {
        return resign(CoachOwner.DEFAULT, id);
    }

    public synchronized PracticeGameResponse resign(String owner, String id) {
        Game game = require(owner, id);
        if (!"ACTIVE".equals(game.status)) {
            throw new IllegalArgumentException("This practice game is finished");
        }
        game.status = "RESIGNED";
        game.result = game.playerColor == Side.WHITE ? "BLACK_WINS" : "WHITE_WINS";
        return snapshot(game, "You resigned.");
    }

    public synchronized PracticeGameResponse get(String id) {
        return get(CoachOwner.DEFAULT, id);
    }

    public synchronized PracticeGameResponse get(String owner, String id) {
        return snapshot(require(owner, id), null);
    }

    /** Lower ratings get a shallower search, which is a deliberately simple strength proxy. */
    int depthForRating(int rating) {
        if (rating <= 600) return 1;
        if (rating <= 800) return 2;
        if (rating <= 1000) return 3;
        if (rating <= 1200) return 4;
        if (rating <= 1400) return 5;
        if (rating <= 1600) return 6;
        if (rating <= 1800) return 8;
        if (rating <= 2000) return 9;
        if (rating <= 2200) return 10;
        if (rating <= 2400) return 11;
        return 12;
    }

    private void engineReply(Game game) {
        int depth = depthForRating(game.rating);
        StockfishEvaluationResponse evaluation = evaluate(game.board.getFen(), depth);
        Move reply;
        try {
            reply = legalMove(game.board, evaluation.bestMove());
        } catch (RuntimeException invalid) {
            throw new CoachUnavailableException("The engine did not return a legal move");
        }
        int moveNumber = game.board.getMoveCounter();
        String color = game.board.getSideToMove().name();
        String uci = reply.toString().toLowerCase(Locale.ROOT);
        game.board.doMove(reply);
        game.moves.add(new PracticePlayedMove(
                game.moves.size() + 1,
                moveNumber,
                color,
                uci,
                null,
                null,
                null,
                "Engine reply."));
        updateStatus(game);
    }

    private MoveAnalysisResponse analyze(String beforeFen, String afterFen) {
        StockfishEvaluationResponse before = evaluate(beforeFen, analysisDepth);
        StockfishEvaluationResponse after = evaluate(afterFen, analysisDepth);
        if (!hasScore(before) || !hasScore(after)) {
            return null;
        }
        return analysisService.analyzeEvaluations(before, after);
    }

    private boolean hasScore(StockfishEvaluationResponse evaluation) {
        return evaluation != null
                && (evaluation.centipawns() != null || evaluation.mateIn() != null);
    }

    private String comment(MoveAnalysisResponse analysis) {
        if (analysis == null || analysis.classification() == null) {
            return "No engine verdict is available for this move.";
        }
        MoveClassification classification = analysis.classification();
        String best = analysis.bestMove() == null ? null : " The engine preferred " + analysis.bestMove() + ".";
        return switch (classification) {
            case BRILLIANT -> "Brilliant move.";
            case BEST -> "Best move.";
            case EXCELLENT -> "Excellent move.";
            case GOOD -> "Good move.";
            case INACCURACY -> "Inaccuracy. You lost "
                    + expectedPoints(analysis.expectedPointsLoss()) + " expected points." + best;
            case MISTAKE -> "Mistake. You lost "
                    + expectedPoints(analysis.expectedPointsLoss()) + " expected points." + best;
            case BLUNDER -> "Blunder. You lost "
                    + expectedPoints(analysis.expectedPointsLoss()) + " expected points." + best;
        };
    }

    private String expectedPoints(double loss) {
        return String.format(Locale.ROOT, "%.2f", loss);
    }

    private void updateStatus(Game game) {
        if (game.board.isMated()) {
            game.status = "CHECKMATE";
            game.result = game.board.getSideToMove() == Side.WHITE ? "BLACK_WINS" : "WHITE_WINS";
        } else if (game.board.isDraw() || game.board.isStaleMate()) {
            game.status = "DRAW";
            game.result = "DRAW";
        }
    }

    private PracticeGameResponse snapshot(Game game, String message) {
        return new PracticeGameResponse(
                game.id,
                game.board.getFen(),
                game.playerColor.name(),
                game.board.getSideToMove().name(),
                game.rating,
                game.status,
                game.result,
                message,
                List.copyOf(game.moves));
    }

    private Game require(String owner, String id) {
        String key = id == null ? null : key(CoachOwner.normalize(owner), id);
        Game game = key == null ? null : games.get(key);
        if (game == null) {
            throw new NoSuchElementException("Practice game not found");
        }
        return game;
    }

    private static String key(String owner, String id) {
        return owner + "\u0000" + id;
    }

    private String normalizeUci(String uci) {
        if (uci == null || !uci.trim().toLowerCase(Locale.ROOT)
                .matches("[a-h][1-8][a-h][1-8][qrbn]?")) {
            throw new IllegalArgumentException("Invalid move");
        }
        return uci.trim().toLowerCase(Locale.ROOT);
    }

    private Move legalMove(Board board, String uci) {
        if (uci == null || !uci.matches("[a-h][1-8][a-h][1-8][qrbn]?")) {
            throw new IllegalArgumentException("Invalid move");
        }
        for (Move move : board.legalMoves()) {
            if (move.toString().equalsIgnoreCase(uci)) {
                return move;
            }
        }
        throw new IllegalArgumentException("Illegal move");
    }

    private Side parseColor(String color) {
        if (color == null || color.isBlank() || "white".equalsIgnoreCase(color)
                || "w".equalsIgnoreCase(color)) {
            return Side.WHITE;
        }
        if ("black".equalsIgnoreCase(color) || "b".equalsIgnoreCase(color)) {
            return Side.BLACK;
        }
        throw new IllegalArgumentException("Color must be white or black");
    }

    private String pieceName(Board board, Square square) {
        Piece piece = board.getPiece(square);
        return piece == Piece.NONE ? "PAWN" : piece.getPieceType().name();
    }

    private StockfishEvaluationResponse evaluate(String fen, int depth) {
        try {
            return engine.evaluate(fen, depth);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CoachUnavailableException("The engine was interrupted");
        } catch (IOException unavailable) {
            throw new CoachUnavailableException("The chess engine is unavailable");
        }
    }

    private static final class Game {
        private final String id;
        private final Side playerColor;
        private final int rating;
        private final Board board = new Board();
        private final List<PracticePlayedMove> moves = new ArrayList<>();
        private String status = "ACTIVE";
        private String result;

        private Game(String id, Side playerColor, int rating) {
            this.id = id;
            this.playerColor = playerColor;
            this.rating = rating;
        }
    }
}
