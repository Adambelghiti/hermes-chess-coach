package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import com.hermeschesscoach.model.MoveClassification;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit opt-in live calibration; default Maven tests use deterministic transcripts/mocks. */
class BrilliantConsistencyBenchmark {
    @Test
    void measureAnonymousAnalyticalControlsSeparatelyFromExternalLabels() throws Exception {
        String executable = System.getenv().getOrDefault("STOCKFISH_PATH", "D:/tools/stockfish/stockfish.exe");
        assertTrue(Files.isRegularFile(Path.of(executable)), "Stockfish executable not found");
        var material = new MaterialEvaluationService();
        var sacrifices = new SacrificeDetectionService(new StaticExchangeService(material), material);
        var points = new ExpectedPointsService();
        var engine = new MeasuredEngine(executable);
        var analysis = new GameAnalysisService(engine, new MoveAnalysisService(), points);
        var advanced = new AdvancedMoveAnalysisService(engine, sacrifices, new BrilliantMoveService(points, material));
        var retained = RetainedOfferDetectionTest.rfe1();
        var alreadyWinning = BrilliantPolicyFixtures.move("5r1k/6pp/4Q2N/8/8/8/Q7/K7 w - - 0 1", "e6g8", 1500);
        var preExisting = BrilliantPolicyFixtures.move(retained.afterFen().replace(" b ", " w "), "a2a3", 1500);
        var controls = List.of(BrilliantPolicyFixtures.direct(), BrilliantPolicyFixtures.indirect(),
                BrilliantPolicyFixtures.unsound(), alreadyWinning, preExisting,
                BrilliantPolicyFixtures.exchange(800), BrilliantPolicyFixtures.exchange(2400));
        var names = List.of("direct-smothered-mate", "indirect-clearance", "unsound-queen-offer",
                "already-winning", "pre-existing-compensation", "exchange-rating-800", "exchange-rating-2400");
        System.out.println("ANALYTICAL CONTROLS: legal/tactical fixtures, not verified Chess.com labels; excluded from real-game metrics.");
        for (int i = 0; i < controls.size(); i++) {
            var move = controls.get(i);
            int initialProcesses = engine.searches.size();
            long initialNodes = engine.nodes();
            long start = System.nanoTime();
            var independent = analysis.analyzeMove(move.beforeFen(), move.afterFen(), 15);
            int beforeAdvanced = engine.searches.size();
            long beforeAdvancedNodes = engine.nodes();
            var result = advanced.analyzeAdvancedMove(move, independent, 15);
            System.out.printf("CONTROL %s | before=%s after=%s beforeMate=%s afterMate=%s EP-loss=%.9f | final=%s details=%s%n",
                    names.get(i), independent.beforeEvaluation(), independent.afterEvaluation(), independent.beforeMateIn(),
                    independent.afterMateIn(), independent.expectedPointsLoss(), result.analysis().classification(), result.brilliantDetails());
            System.out.println("CONTROL candidates=" + sacrifices.detectSacrifices(move));
            System.out.printf("CONTROL work: totalProcesses=%d nodes=%d extraProcesses=%d extraNodes=%d ms=%d%n",
                    engine.searches.size() - initialProcesses, engine.nodes() - initialNodes,
                    engine.searches.size() - beforeAdvanced, engine.nodes() - beforeAdvancedNodes,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
            if (names.get(i).equals("unsound-queen-offer") || names.get(i).equals("pre-existing-compensation")) {
                assertNotEquals(MoveClassification.BRILLIANT, result.analysis().classification());
            }
        }
    }

    @Test
    void measureDepth15And20WithoutPrescribingALabel() throws Exception {
        String executable = System.getenv().getOrDefault("STOCKFISH_PATH", "D:/tools/stockfish/stockfish.exe");
        assertTrue(Files.isRegularFile(Path.of(executable)), "Stockfish executable not found");
        var move = RetainedOfferDetectionTest.rfe1();
        var material = new MaterialEvaluationService();
        var sacrifice = new SacrificeDetectionService(new StaticExchangeService(material), material);
        var points = new ExpectedPointsService();
        var brilliant = new BrilliantMoveService(points, material);
        assertEquals(1, sacrifice.detectSacrifices(move).size());

        for (int depth : List.of(15, 20)) {
            var engine = new MeasuredEngine(executable);
            long start = System.nanoTime();
            var before = engine.evaluate(move.beforeFen(), depth);
            var after = engine.evaluate(move.afterFen(), depth);
            long independentMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            long independentNodes = engine.nodes();
            var independent = new GameAnalysisService(engine, new MoveAnalysisService(), points)
                    .analyzeEvaluations(before, after);
            int independentProcesses = engine.searches.size();

            start = System.nanoTime();
            var compared = new BrilliantRootComparison(engine).compare(move, independent, depth);
            long commonMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            int commonProcesses = engine.searches.size() - independentProcesses;
            long commonNodes = engine.nodes() - independentNodes;
            assertTrue(commonProcesses >= 1 && commonProcesses <= 2);

            var finalResult = new AdvancedMoveAnalysisService(engine, sacrifice, brilliant)
                    .analyzeAdvancedMove(move, independent, depth);
            assertEquals(independentProcesses + commonProcesses, engine.searches.size(), "Replay must use cached root searches");
            assertEquals(independent.beforeEvaluation(), finalResult.analysis().beforeEvaluation());
            assertEquals(independent.afterEvaluation(), finalResult.analysis().afterEvaluation());
            assertEquals(independent.expectedPointsLoss(), finalResult.analysis().expectedPointsLoss());
            if (finalResult.analysis().classification() == MoveClassification.BRILLIANT) {
                assertNotNull(compared.quality());
                assertTrue(compared.quality().expectedPointsLoss() <= 0.02);
                assertTrue(compared.quality().afterExpectedPoints() >= 0.45);
                assertTrue(finalResult.brilliantDetails().brilliant());
            }

            System.out.printf("DEPTH %d | independent=%s | after=%s | EP-loss=%.9f%n", depth, before, after, independent.expectedPointsLoss());
            System.out.printf("COMMON depth=%d searches=%d | reason=%s | quality=%s%n",
                    compared.depth(), compared.searches(), compared.reason(), compared.quality());
            if (compared.alternatives() != null) System.out.println("ROOTS " + compared.alternatives());
            System.out.printf("WORK independent: processes=%d nodes=%d ms=%d | common: processes=%d nodes=%d ms=%d%n",
                    independentProcesses, independentNodes, independentMillis, commonProcesses, commonNodes, commonMillis);
            System.out.println("FINAL " + finalResult.analysis().classification() + " | " + finalResult.brilliantDetails());
        }
    }

    private static final class MeasuredEngine extends StockfishService {
        private static final Pattern NODES = Pattern.compile("\\bnodes (\\d+)\\b");
        final List<NodeCount> searches = new ArrayList<>();

        MeasuredEngine(String executable) {
            super(executable);
        }

        long nodes() {
            return searches.stream().mapToLong(search -> search.nodes).sum();
        }

        @Override protected Process startEngine() throws IOException {
            Process nativeProcess = super.startEngine();
            NodeCount count = new NodeCount();
            searches.add(count);
            InputStream monitored = new FilterInputStream(nativeProcess.getInputStream()) {
                @Override public int read(byte[] b, int off, int len) throws IOException {
                    int size = in.read(b, off, len);
                    for (int i = 0; i < size; i++) count.accept((char) b[off + i]);
                    return size;
                }
                @Override public int read() throws IOException {
                    int value = in.read();
                    if (value >= 0) count.accept((char) value);
                    return value;
                }
            };
            return new Process() {
                @Override public OutputStream getOutputStream() { return nativeProcess.getOutputStream(); }
                @Override public InputStream getInputStream() { return monitored; }
                @Override public InputStream getErrorStream() { return nativeProcess.getErrorStream(); }
                @Override public int waitFor() throws InterruptedException { return nativeProcess.waitFor(); }
                @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException { return nativeProcess.waitFor(timeout, unit); }
                @Override public int exitValue() { return nativeProcess.exitValue(); }
                @Override public void destroy() { nativeProcess.destroy(); }
                @Override public Process destroyForcibly() { nativeProcess.destroyForcibly(); return this; }
                @Override public boolean isAlive() { return nativeProcess.isAlive(); }
            };
        }

        private static final class NodeCount {
            final StringBuilder line = new StringBuilder();
            long nodes;

            void accept(char c) {
                if (c == '\n') {
                    var match = NODES.matcher(line);
                    if (match.find()) nodes = Math.max(nodes, Long.parseLong(match.group(1)));
                    line.setLength(0);
                } else line.append(c);
            }
        }
    }
}
