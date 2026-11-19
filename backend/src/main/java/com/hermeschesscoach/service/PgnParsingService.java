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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PgnParsingService {
    private final ChessPositionService chessPositionService;

    // Receive ChessPositionService through constructor injection.
    public PgnParsingService(ChessPositionService chessPositionService) {
        this.chessPositionService = chessPositionService;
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

        Game game = GameLoader.loadNextGame(
                Arrays.asList(pgn.split("\\R")).iterator()
        );

        game.loadMoveText();

        MoveList moves = game.getHalfMoves();

        String[] sanMoves = moves.toSanArray();

        Board board = new Board();
        board.loadFromFen(moves.getStartFen());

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

            // Replay the move.
            if (!board.doMove(move)) {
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