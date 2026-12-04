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
import java.util.LinkedHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;

import java.io.*;
import java.util.concurrent.TimeUnit;
import io.micrometer.core.instrument.MeterRegistry;

@Service
public class StockfishService implements CoachEngine {

    private final String stockfishPath;
    private final long timeoutMillis;
    private final Semaphore processPermits;
    private final int processLimit;
    private volatile MeterRegistry metrics;
    private final int cacheCapacity;
    private final long cacheTtlNanos;
    private final Map<EvaluationKey, CacheEntry> cache = new LinkedHashMap<>(16, 0.75f, true);
    private final ReentrantLock[] evaluationLocks = new ReentrantLock[64];

    public StockfishService(String stockfishPath) {
        this(stockfishPath, 15_000);
    }

    StockfishService(String stockfishPath, long timeoutMillis) {
        this(stockfishPath, timeoutMillis, 2, 256, 300000);
    }

    @Autowired
    public StockfishService(@Value("${stockfish.path}") String stockfishPath,
            @Value("${stockfish.timeout-millis:15000}") long timeoutMillis,
            @Value("${stockfish.max-processes:2}") int maxProcesses,
            @Value("${stockfish.cache-capacity:256}") int cacheCapacity,
            @Value("${stockfish.cache-ttl-millis:300000}") long cacheTtlMillis) {
        if (timeoutMillis < 1 || maxProcesses < 1 || cacheCapacity < 0 || cacheTtlMillis < 1) {
            throw new IllegalArgumentException("Invalid engine resource limits");
        }
        this.stockfishPath = stockfishPath;
        this.timeoutMillis = timeoutMillis;
        this.processPermits = new Semaphore(maxProcesses, true);
        this.processLimit = maxProcesses;
        this.cacheCapacity = cacheCapacity;
        this.cacheTtlNanos = TimeUnit.MILLISECONDS.toNanos(cacheTtlMillis);
        Arrays.setAll(evaluationLocks, index -> new ReentrantLock());
    }

    @Autowired
    public void observe(MeterRegistry registry) {
        metrics = registry;
        registry.gauge("hermes.engine.slots.busy", this, engine -> engine.processLimit - engine.processPermits.availablePermits());
        registry.gauge("hermes.engine.cache.entries", this, StockfishService::cacheSize);
    }

    private int cacheSize() { synchronized (cache) { return cache.size(); } }

    /** Cheap UCI startup/readiness handshake, using the same permits, watchdog and cleanup as analysis. */
    public boolean checkReady(long budgetMillis) throws IOException, InterruptedException {
        if (budgetMillis < 100 || budgetMillis > 5000) throw new IllegalArgumentException("Probe budget must be 100–5000 ms");
        return runEngine(null, 0, 0, List.of(), budgetMillis, reader -> true);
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
        return cached(new EvaluationKey(fen, depth, 0), () -> runEngine(fen, depth, 0, this::readEvaluation));
    }

    private StockfishEvaluationResponse readEvaluation(
            BufferedReader reader) throws IOException {

        Integer centipawns = null;
        Integer mateIn = null;
        int depth = 0;

        String line;

        while ((line = reader.readLine()) != null) {

            // Bounds are not exact evaluations, just as in the MultiPV parser.
            if (line.startsWith("info depth ")
                    && !line.contains(" lowerbound")
                    && !line.contains(" upperbound")) {

                String[] parts = line.split("\\s+");
                int scoreDepth = 0;
                Integer scoreCentipawns = null;
                Integer scoreMateIn = null;

                for (int i = 0; i < parts.length - 1; i++) {

                    // Extract the search depth.
                    if (parts[i].equals("depth")) {
                        scoreDepth = Integer.parseInt(parts[i+1]);
                    }

                    // Extract the evaluation score.
                    if (parts[i].equals("score")
                            && i + 2 < parts.length) {

                        String scoreType = parts[i+1];
                        int scoreValue = Integer.parseInt(parts[i+2]);

                        if (scoreType.equals("cp")) {
                            scoreCentipawns = scoreValue;
                            scoreMateIn = null;
                        } else if (scoreType.equals("mate")) {
                            scoreMateIn = scoreValue;
                            scoreCentipawns = null;
                        }
                    }
                }
                // Commit the score and its own depth together. Progress-only
                // info must not relabel an earlier score as a deeper search.
                if (scoreCentipawns != null || scoreMateIn != null) {
                    centipawns = scoreCentipawns;
                    mateIn = scoreMateIn;
                    depth = scoreDepth;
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
            if (line.startsWith("info depth ") && (line.contains(" score ") || line.contains(" pv "))) {

                EngineLine engineLine = parseEngineLine(line);

                // A later bound must invalidate a stale exact rank at this depth.
                // Keep the rank/depth, but never expose the bound as an exact score.
                if (engineLine != null && (line.contains(" lowerbound") || line.contains(" upperbound"))) {
                    engineLine = new EngineLine(engineLine.rank(), engineLine.depth(), null, null, engineLine.moves());
                }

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

        return new EngineLine(rank, depth, centipawns, mateIn, List.copyOf(moves));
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
        return cached(new EvaluationKey(fen, depth, variations),
                () -> checkedMultiPv(fen, depth, variations, List.of(),
                        runEngine(fen, depth, variations, this::readMultiPv)));
    }

    @Override
    public MultiPvResponse analyzeLines(String fen, int depth, int variations)
            throws IOException, InterruptedException {
        return evaluateMultiPv(fen, depth, variations);
    }

    /** One common-root search; searchmoves is validated, canonicalized, and part of the cache key. */
    public MultiPvResponse evaluateRootMoves(String fen, int depth, List<String> roots)
            throws IOException, InterruptedException {
        ReviewExecution.checkpoint();
        if (depth < 1 || depth > 20) throw new IllegalArgumentException("Depth must be between 1 and 20");
        validateFen(fen);
        if (roots == null || roots.size() < 2 || roots.size() > 5
                || roots.stream().anyMatch(root -> root == null || !root.matches("[a-h][1-8][a-h][1-8][qrbn]?"))
                || roots.stream().distinct().count() != roots.size()
                || !RootMoveValidation.legalRoots(fen).containsAll(roots)) {
            throw new IllegalArgumentException("Search requires two to five distinct legal roots");
        }
        List<String> selected = roots.stream().sorted().toList();
        return cached(new EvaluationKey(fen, depth, selected.size(), selected),
                () -> checkedMultiPv(fen, depth, selected.size(), selected,
                        runEngine(fen, depth, selected.size(), selected, this::readMultiPv)));
    }

    private MultiPvResponse checkedMultiPv(String fen, int depth, int variations, List<String> roots,
            MultiPvResponse response) throws InterruptedException {
        ReviewExecution.checkpoint();
        return RootMoveValidation.complete(fen, response, depth, variations, roots)
                ? response : new MultiPvResponse(response.bestMove(), List.of());
    }

    private <T> T runEngine(String fen, int depth, int variations, EngineReader<T> read)
            throws IOException, InterruptedException {
        return runEngine(fen, depth, variations, List.of(), read);
    }

    private <T> T runEngine(String fen, int depth, int variations, List<String> roots, EngineReader<T> read)
            throws IOException, InterruptedException {
        return runEngine(fen, depth, variations, roots, timeoutMillis, read);
    }

    private <T> T runEngine(String fen, int depth, int variations, List<String> roots, long budgetMillis, EngineReader<T> read)
            throws IOException, InterruptedException {
        ReviewExecution.checkpoint();
        long began = System.nanoTime();
        if (!processPermits.tryAcquire(budgetMillis, TimeUnit.MILLISECONDS)) {
            throw new EngineTimeoutException(null);
        }
        Process ownedProcess = null;
        try {
            ReviewExecution.checkpoint();
            Process process = startEngine();
            ownedProcess = process;
            if (metrics != null) metrics.counter("hermes.engine.process.starts").increment();
            AtomicBoolean timedOut = new AtomicBoolean();
            ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
            ScheduledFuture<?> timeout = null;
            try {
                ReviewExecution.register(process);
                timeout = scheduler.schedule(() -> {
                    timedOut.set(true);
                    process.destroyForcibly();
                }, budgetMillis, TimeUnit.MILLISECONDS);
                try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream()));
                     BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    sendCommand(writer, "uci");
                    readUntil(reader, "uciok");
                    sendCommand(writer, "setoption name Threads value 1");
                    sendCommand(writer, "setoption name Hash value 16");
                    if (variations > 0) sendCommand(writer, "setoption name MultiPV value " + variations);
                    sendCommand(writer, "isready");
                    readUntil(reader, "readyok");
                    ReviewExecution.checkpoint();
                    if (depth > 0) {
                        sendCommand(writer, "position fen " + fen);
                        // Stockfish requires searchmoves to be the final go option.
                        sendCommand(writer, "go depth " + depth
                                + (roots.isEmpty() ? "" : " searchmoves " + String.join(" ", roots)));
                    }
                    T result = read.read(reader);
                    ReviewExecution.checkpoint();
                    sendCommand(writer, "quit");
                    if (timedOut.get()) throw new EngineTimeoutException(null);
                    return result;
                }
            } catch (IOException exception) {
                ReviewExecution.checkpoint();
                if (timedOut.get()) throw new EngineTimeoutException(exception);
                throw exception;
            } catch (NumberFormatException | IndexOutOfBoundsException exception) {
                throw new IOException("Invalid engine response", exception);
            } finally {
                if (timeout != null) timeout.cancel(false);
                scheduler.shutdownNow();
                cleanupProcess(process);
            }
        } finally {
            // Fail closed if the OS could not reap a native process. Reusing
            // its slot would allow subsequent calls to exceed the process cap.
            if (ownedProcess == null || !ownedProcess.isAlive()) processPermits.release();
            else {
                if (metrics != null) metrics.counter("hermes.engine.process.unreaped").increment();
                org.slf4j.LoggerFactory.getLogger(StockfishService.class).error("Engine cleanup failed; slot quarantined until restart");
            }
            if (metrics != null) metrics.timer("hermes.engine.duration", "mode", depth == 0 ? "probe"
                    : variations == 0 ? "single" : roots.isEmpty() ? "multipv" : "targeted")
                    .record(System.nanoTime() - began, TimeUnit.NANOSECONDS);
        }
    }

    private void cleanupProcess(Process process) {
        boolean interrupted = Thread.interrupted();
        boolean exited = false;
        try {
            if (interrupted) process.destroyForcibly();
            try { exited = process.waitFor(2, TimeUnit.SECONDS); }
            catch (InterruptedException exception) { interrupted = true; }
            if (!exited) {
                process.destroyForcibly();
                // Reap after forced termination even if the first wait was interrupted.
                try { process.waitFor(2, TimeUnit.SECONDS); }
                catch (InterruptedException exception) { interrupted = true; }
            }
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            ReviewExecution.unregister(process);
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    @SuppressWarnings("unchecked") // Key includes mode: single evaluation and MultiPV cannot collide.
    private <T> T cached(EvaluationKey key, EngineCall<T> call) throws IOException, InterruptedException {
        ReviewExecution.checkpoint();
        ReentrantLock lock = evaluationLocks[Math.floorMod(key.hashCode(), evaluationLocks.length)];
        lock.lockInterruptibly();
        try {
            ReviewExecution.checkpoint();
            synchronized (cache) {
                CacheEntry entry = cache.get(key);
                if (entry != null && System.nanoTime() - entry.createdNanos < cacheTtlNanos) {
                    if (metrics != null) metrics.counter("hermes.engine.cache.access", "outcome", "hit").increment();
                    return (T) entry.value;
                }
                cache.remove(key);
            }
            if (metrics != null) metrics.counter("hermes.engine.cache.access", "outcome", "miss").increment();
            T result = call.run();
            ReviewExecution.checkpoint();
            if (cacheCapacity > 0 && cacheable(result, key.depth)) {
                synchronized (cache) {
                    cache.put(key, new CacheEntry(result, System.nanoTime()));
                    while (cache.size() > cacheCapacity) cache.remove(cache.keySet().iterator().next());
                }
            }
            return result;
        } finally {
            lock.unlock();
        }
    }

    private boolean cacheable(Object result, int depth) {
        if (result instanceof StockfishEvaluationResponse evaluation)
            return evaluation.depth() >= depth && (evaluation.centipawns() != null || evaluation.mateIn() != null);
        if (result instanceof MultiPvResponse multiPv)
            return !multiPv.lines().isEmpty() && multiPv.lines().stream()
                    .allMatch(line -> line.depth() >= depth && (line.centipawns() != null || line.mateIn() != null));
        return false;
    }

    private record EvaluationKey(String fen, int depth, int variations, List<String> roots) {
        EvaluationKey(String fen, int depth, int variations) {
            this(fen, depth, variations, List.of());
        }
    }
    private record CacheEntry(Object value, long createdNanos) {}
    @FunctionalInterface
    private interface EngineCall<T> { T run() throws IOException, InterruptedException; }
    @FunctionalInterface
    private interface EngineReader<T> { T read(BufferedReader reader) throws IOException; }
}
