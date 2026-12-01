package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import com.github.bhlangonijr.chesslib.move.MoveList;
import com.github.bhlangonijr.chesslib.game.Player;
import com.hermeschesscoach.dto.PlayedMove;
import com.github.bhlangonijr.chesslib.game.Game;
import com.github.bhlangonijr.chesslib.pgn.GameLoader;
import com.hermeschesscoach.dto.PgnAnalysisResponse;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PgnParsingService {
    private final ChessPositionService chessPositionService;
    private final int maxPlies;

    // Receive ChessPositionService through constructor injection.
    public PgnParsingService(ChessPositionService chessPositionService) {
        this(chessPositionService, 512);
    }

    @Autowired
    public PgnParsingService(ChessPositionService chessPositionService, @Value("${review.max-plies:512}") int maxPlies) {
        if (maxPlies < 1 || maxPlies > 2048) throw new IllegalArgumentException("Review ply budget must be 1–2048");
        this.chessPositionService = chessPositionService;
        this.maxPlies = maxPlies;
    }

    public PgnAnalysisResponse parse(String pgn) throws Exception {
        //  Charger le PGN dans un objet Game
        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        //  Charger le texte des coups
        game.loadMoveText();

        // Generate all board positions from the parsed moves.
        List<String> positions =
                chessPositionService.getPositionHistory(game.getHalfMoves());

        // Retrieve the final board position.
        String finalFen = positions.getLast();

        // Extract player information and move count.
        String black= game.getBlackPlayer().getName();
        String white= game.getWhitePlayer().getName();
        int moveCount= game.getHalfMoves().size();

        return new PgnAnalysisResponse(white, black , moveCount, finalFen);
    }

    public List<String> getPositionHistory(String pgn) throws Exception {

        // Parse the PGN into a Game object.
        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        // Load the moves from the game.
        game.loadMoveText();

        // Generate the position history from the parsed moves.
        return chessPositionService.getPositionHistory(
                game.getHalfMoves()
        );
    }

    public List<PlayedMove> getPlayedMoves(String pgn)
            throws Exception {

        try {
            return readPlayedMoves(normalizeReviewPgn(pgn));
        } catch (Exception exception) {
            // Confine client-input translation to parsing, never engine analysis.
            throw new InvalidPgnException(exception);
        }
    }

    private List<PlayedMove> readPlayedMoves(String pgn) throws Exception {

        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        game.loadMoveText();

        MoveList moves = game.getHalfMoves();
        if (moves.size() > maxPlies) throw new IllegalArgumentException("Review history exceeds ply budget");

        validateReviewStartFen(moves.getStartFen());
        String[] sanMoves = moves.toSanArray();

        Board board = new Board();
        board.loadFromFen(moves.getStartFen());

        if (startsWithBlackMoveMarker(pgn) && board.getSideToMove() == Side.WHITE) {
            throw new IllegalArgumentException(
                    "PGN marks Black to move from a White-to-move position");
        }

        List<PlayedMove> playedMoves = new ArrayList<>();

        for (int i = 0; i < moves.size(); i++) {

            Move move = moves.get(i);

            // Retrieve metadata before playing the move.
            String beforeFen = board.getFen();

            Side side = board.getSideToMove();

            int moveNumber = board.getMoveCounter();

            Player player = side == Side.WHITE
                    ? game.getWhitePlayer()
                    : game.getBlackPlayer();

            String uci = move.toString();

            // Chesslib validates side, promotion and king safety, but not piece
            // geometry; a SAN pawn push can otherwise become an arbitrary-range
            // move. Require membership in the board's legal move set first.
            if (!board.legalMoves().contains(move)) {
                throw new IllegalArgumentException("Illegal move: " + uci);
            }

            // Replay the move.
            if (!board.doMove(move, true)) {
                throw new IllegalArgumentException(
                        "Invalid move: " + uci
                );
            }

            String afterFen = board.getFen();

            // Store the played move and its metadata.
            playedMoves.add(new PlayedMove(
                i+1,
            moveNumber,
                    side.name(),
                    player.getName(),
                    extractRating(pgn, side),
                uci,
                sanMoves[i],
                beforeFen,
                afterFen
        ));
        }

        return playedMoves;
    }

    private String normalizeReviewPgn(String pgn) {
        if (pgn == null || pgn.isBlank()) {
            throw new IllegalArgumentException("Missing PGN");
        }
        pgn = pgn.stripLeading();
        if (pgn.startsWith("\uFEFF")) {
            pgn = pgn.substring(1);
        }
        StringBuilder cleaned = new StringBuilder();
        boolean comment = false;
        boolean lineComment = false;
        boolean tag = false;
        boolean quoted = false;
        boolean escaped = false;
        int variations = 0;
        for (char c : pgn.toCharArray()) {
            if (lineComment) {
                if (c == '\n' || c == '\r') {
                    lineComment = false;
                    cleaned.append('\n');
                }
                continue;
            }
            if (comment) {
                if (c == '}') {
                    comment = false;
                    cleaned.append(' ');
                }
                continue;
            }
            if (tag) {
                cleaned.append(c);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\' && quoted) {
                    escaped = true;
                } else if (c == '"') {
                    quoted = !quoted;
                } else if (c == ']' && !quoted) {
                    tag = false;
                }
                continue;
            }
            switch (c) {
                case '[' -> tag = true;
                case '{' -> comment = true;
                case ';' -> lineComment = true;
                case '(' -> {
                    if (++variations > 32) {
                        throw new IllegalArgumentException("Too many nested variations");
                    }
                }
                case ')' -> {
                    if (--variations < 0) {
                        throw new IllegalArgumentException("Unbalanced variation");
                    }
                }
                case '}', ']' -> throw new IllegalArgumentException("Unexpected delimiter");
                default -> { }
            }
            if (!comment && !lineComment) {
                cleaned.append(c);
            } else {
                cleaned.append(' ');
            }
        }
        if (comment || tag || variations != 0) {
            throw new IllegalArgumentException("Unclosed PGN structure");
        }

        StringBuilder headers = new StringBuilder();
        StringBuilder moveText = new StringBuilder();
        for (String line : cleaned.toString().split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.startsWith("[")) {
                // Possessive repetition avoids regex stack growth on long tag values.
                if (!moveText.toString().isBlank()
                        || !trimmed.matches("\\[[A-Za-z0-9_]+\\s+\"(?:[^\"\\\\]++|\\\\[\"\\\\])*+\"\\s*\\]")) {
                    throw new IllegalArgumentException("Invalid PGN tag");
                }
                headers.append(trimmed).append('\n');
            } else {
                moveText.append(trimmed).append(' ');
            }
        }
        // Chesslib otherwise silently discards movetext without a result marker.
        String text = moveText.toString().strip();
        Matcher result = Pattern.compile("(?<!\\S)(?:1-0|0-1|1/2-1/2|\\*)(?!\\S)").matcher(text);
        if (result.find()) {
            if (result.end() != text.length()) {
                throw new IllegalArgumentException("Expected a single game");
            }
        } else {
            text += " *";
        }
        return headers + "\n" + text;
    }

    private boolean startsWithBlackMoveMarker(String pgn) {
        for (String line : pgn.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("[")) {
                continue;
            }
            return trimmed.matches("^\\d+\\s*\\.\\.\\..*");
        }
        return false;
    }

    private void validateReviewStartFen(String fen) {
        if (fen == null || !fen.matches(
                "[prnbqkPRNBQK1-8/]+ [wb] (-|K?Q?k?q?) (-|[a-h][36]) [0-9]+ [1-9][0-9]*")) {
            throw new IllegalArgumentException("Invalid starting FEN");
        }
        String placement = fen.split(" ")[0];
        String[] ranks = placement.split("/", -1);
        if (ranks.length != 8
                || placement.chars().filter(c -> c == 'K').count() != 1
                || placement.chars().filter(c -> c == 'k').count() != 1) {
            throw new IllegalArgumentException("Invalid starting board");
        }
        for (String rank : ranks) {
            int squares = 0;
            for (char c : rank.toCharArray()) {
                squares += Character.isDigit(c) ? c - '0' : 1;
            }
            if (squares != 8) {
                throw new IllegalArgumentException("Invalid starting board rank");
            }
        }
    }

    private Integer extractRating(String pgn, Side side) {

        String tag = side == Side.WHITE
                ? "WhiteElo"
                : "BlackElo";

        Pattern pattern = Pattern.compile(
                "(?m)^\\s*\\[" + tag + "\\s+\"(\\d{1,5})\"\\s*\\]"
        );

        Matcher matcher = pattern.matcher(pgn);

        if (matcher.find()) {

            int rating = Integer.parseInt(matcher.group(1));

            return rating > 0 ? rating : null;
        }

        return null;
    }
}
