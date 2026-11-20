package com.hermeschesscoach.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.hermeschesscoach.dto.StockfishEvaluationResponse;

import com.github.bhlangonijr.chesslib.Board;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import com.hermeschesscoach.dto.EngineLine;
import com.hermeschesscoach.dto.MultiPvResponse;

import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

import java.io.*;
import java.util.concurrent.TimeUnit;

@Service
public class StockfishService {

    private final String stockfishPath;
    private final long timeoutMillis;

    @Autowired
    public StockfishService(
            @Value("${stockfish.path}") String stockfishPath) {
        this(stockfishPath, 15_000);
    }

    StockfishService(String stockfishPath, long timeoutMillis) {
        this.stockfishPath = stockfishPath;
        this.timeoutMillis = timeoutMillis;
    }

    protected Process startEngine() throws IOException {
        return new ProcessBuilder(stockfishPath).redirectErrorStream(true).start();
    }

    private void sendCommand(
            BufferedWriter writer, String command)
            throws IOException {

        // Write the command and flush the buffer.
        writer.write(command);
        writer.newLine();
        writer.flush();
    }

    private String readUntil(
            BufferedReader reader, String prefix)
            throws IOException {

        String line;

        // Read output until the expected response arrives.
        while ((line = reader.readLine()) != null) {

            if (line.startsWith(prefix)) {
                return line;
            }
        }

        throw new IOException(
                "Stockfish response not found: " + prefix
        );
    }


    public StockfishEvaluationResponse evaluate(String fen, int depth)
            throws IOException, InterruptedException {

        if (depth < 1 || depth > 20) {
            throw new IllegalArgumentException(
                    "Depth must be between 1 and 20"
            );
        }

        validateFen(fen);

        Process process = startEngine();

        AtomicBoolean timedOut = new AtomicBoolean(false);

        ScheduledExecutorService scheduler =
                Executors.newSingleThreadScheduledExecutor();

        ScheduledFuture<?> timeout = scheduler.schedule(() -> {
            timedOut.set(true);
            process.destroyForcibly();
        }, timeoutMillis, TimeUnit.MILLISECONDS);

        try (
                BufferedWriter writer = new BufferedWriter(
                        new OutputStreamWriter(process.getOutputStream())
                );

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream())
                )
        ) {

            // Initialize the UCI protocol.
            sendCommand(writer, "uci");
            readUntil(reader, "uciok");

            // Wait until the engine is ready.
            sendCommand(writer, "isready");
            readUntil(reader, "readyok");

            // Load the requested position.
            sendCommand(writer, "position fen " + fen);

            // Start the search at the requested depth.
            sendCommand(writer, "go depth " + depth);

            // Read the complete engine evaluation.
            StockfishEvaluationResponse result = readEvaluation(reader);

            // Request a graceful shutdown.
             sendCommand(writer, "quit");

            if (timedOut.get()) {
                throw new EngineTimeoutException(null);
            }

            // Return the evaluation.
             return result;

        } catch (IOException e) {

            if (timedOut.get()) {
                throw new EngineTimeoutException(e);
            }

            throw e;

        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            throw new IOException("Invalid engine response", e);
        } finally {

            timeout.cancel(false);
            scheduler.shutdownNow();

            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        }
    }

    private StockfishEvaluationResponse readEvaluation(
            BufferedReader reader) throws IOException {

        Integer centipawns = null;
        Integer mateIn = null;
        int depth = 0;

        String line;

        while ((line = reader.readLine()) != null) {

            // Extract search information.
            if (line.startsWith("info depth ")) {

                String[] parts = line.split("\\s+");

                for (int i = 0; i < parts.length - 1; i++) {

                    // Extract the search depth.
                    if (parts[i].equals("depth")) {
                        depth = Integer.parseInt(parts[i+1]);
                    }

                    // Extract the evaluation score.
                    if (parts[i].equals("score")
                            && i + 2 < parts.length) {

                        String scoreType = parts[i+1];
                        int scoreValue = Integer.parseInt(parts[i+2]);

                        if (scoreType.equals("cp")) {
                            centipawns = scoreValue;
                            mateIn = null;
                        } else if (scoreType.equals("mate")) {
                            mateIn = scoreValue;
                            centipawns = null;
                        }
                    }
                }
            }

            // Return the evaluation when the search finishes.
            if (line.startsWith("bestmove ")) {

                String bestMove = line.split("\\s+")[1];

                return new StockfishEvaluationResponse(
                    bestMove,
                centipawns,
                        mateIn,
                    depth
            );
            }
        }

        throw new IOException("Stockfish evaluation not found");
    }
    public String getBestMove(String fen, int depth)
            throws IOException, InterruptedException {

        return evaluate(fen, depth).bestMove();
    }

    private void validateFen(String fen) {

        if (fen == null || fen.isBlank()
                || fen.contains("\n") || fen.contains("\r")) {
            throw new IllegalArgumentException("Invalid FEN");
        }

        if (!fen.matches(
                "[prnbqkPRNBQK1-8/]+ [wb] (-|K?Q?k?q?) (-|[a-h][36]) [0-9]+ [1-9][0-9]*")) {
            throw new IllegalArgumentException("Invalid FEN format");
        }

        String placement = fen.split(" ")[0];
        String[] ranks = placement.split("/", -1);

        if (ranks.length != 8
                || placement.chars().filter(c -> c == 'K').count() != 1
                || placement.chars().filter(c -> c == 'k').count() != 1) {
            throw new IllegalArgumentException("Invalid board placement");
        }

        for (String rank : ranks) {
            int squares = 0;

            for (char c : rank.toCharArray()) {
                squares += Character.isDigit(c) ? c - '0' : 1;
            }

            if (squares != 8) {
                throw new IllegalArgumentException("Invalid board rank");
            }
        }

        try {
            // Load the position using Chesslib.
            Board board = new Board();
            board.loadFromFen(fen);

        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Invalid FEN", e);
        }
    }

    private MultiPvResponse readMultiPv(
            BufferedReader reader) throws IOException {

        Map<Integer, EngineLine> lines = new TreeMap<>();

        String line;

        while ((line = reader.readLine()) != null) {

            // Parse complete principal variations.
            if (line.startsWith("info depth ")
                    && line.contains(" pv ")
                    && line.contains(" score ")
                    && !line.contains(" lowerbound")
                    && !line.contains(" upperbound")) {

                EngineLine engineLine = parseEngineLine(line);

                if (engineLine != null) {

                    EngineLine previous =
                            lines.get(engineLine.rank());

                    if (previous == null
                            || engineLine.depth() >= previous.depth()) {

                        lines.put(engineLine.rank(),engineLine);
                    }
                }
            }

            // Return the final search result.
            if (line.startsWith("bestmove ")) {

                String bestMove = line.split("\\s+")[1];

                return new MultiPvResponse(
                    bestMove,
                List.copyOf(lines.values())
            );
            }
        }

        throw new IOException("Stockfish MultiPV result not found");
    }
    private EngineLine parseEngineLine(String line) {

        String[] parts = line.trim().split("\\s+");

        int rank = 1;
        int depth = 0;

        Integer centipawns = null;
        Integer mateIn = null;

        List<String> moves = new ArrayList<>();

        for (int i = 0; i < parts.length; i++) {

            switch (parts[i]) {

                case "depth" -> {
                    depth = Integer.parseInt(parts[++i]);
                }

                case "multipv" -> {
                    rank = Integer.parseInt(parts[++i]);
                }

                case "score" -> {

                    String scoreType = parts[++i];
                    int scoreValue = Integer.parseInt(parts[++i]);

                    if (scoreType.equals("cp")) {
                        centipawns = scoreValue;
                    } else if (scoreType.equals("mate")) {
                        mateIn = scoreValue;
                    }
                }

                case "pv" -> {

                    moves.addAll(
                            Arrays.asList(parts)
                                    .subList(i + 1, parts.length)
                    );

                    return new EngineLine(
                            rank,
                            depth,
                            centipawns,
                            mateIn,
                            List.copyOf(moves)
                    );
                }
            }
        }

        return null;
    }

    public MultiPvResponse evaluateMultiPv(
            String fen, int depth, int variations)
            throws IOException, InterruptedException {

        if (depth < 1 || depth > 20) {
            throw new IllegalArgumentException(
                    "Depth must be between 1 and 20"
            );
        }
        if (variations < 1 || variations > 5) {
            throw new IllegalArgumentException(
                    "Variations must be between 1 and 5"
            );
        }

        validateFen(fen);

        Process process = startEngine();

        AtomicBoolean timedOut = new AtomicBoolean(false);

        ScheduledExecutorService scheduler =
                Executors.newSingleThreadScheduledExecutor();

        ScheduledFuture<?> timeout = scheduler.schedule(() -> {
            timedOut.set(true);
            process.destroyForcibly();
        }, timeoutMillis, TimeUnit.MILLISECONDS);

        try (
                BufferedWriter writer = new BufferedWriter(
                        new OutputStreamWriter(process.getOutputStream())
                );

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream())
                )
        ) {

            // Initialize the UCI protocol.
            sendCommand(writer, "uci");
            readUntil(reader, "uciok");

            sendCommand(writer,
                    "setoption name MultiPV value " + variations);

            // Wait until the engine is ready.
            sendCommand(writer, "isready");
            readUntil(reader, "readyok");

            // Load the requested position.
            sendCommand(writer, "position fen " + fen);

            // Start the search at the requested depth.
            sendCommand(writer, "go depth " + depth);

            // Read the complete engine evaluation.
            MultiPvResponse result =
                    readMultiPv(reader);
            // Request a graceful shutdown.
            sendCommand(writer, "quit");

            if (timedOut.get()) {
                throw new EngineTimeoutException(null);
            }

            // Return the evaluation.
            return result;

        } catch (IOException e) {

            if (timedOut.get()) {
                throw new EngineTimeoutException(e);
            }

            throw e;

        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            throw new IOException("Invalid engine response", e);
        } finally {

            timeout.cancel(false);
            scheduler.shutdownNow();

            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        }
    }
}
