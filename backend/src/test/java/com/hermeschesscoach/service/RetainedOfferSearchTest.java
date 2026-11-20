package com.hermeschesscoach.service;

import com.github.bhlangonijr.chesslib.Square;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static com.hermeschesscoach.service.RetainedOfferDetectionTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RetainedOfferSearchTest {
    private RetainedOfferSearch search(int budget) throws Exception {
        return new RetainedOfferSearch(BEFORE.replace(" w ", " b "), rfe1().afterFen(), budget);
    }

    @Test
    void incompleteProofFailsClosedAndCannotResetItsBudget() throws Exception {
        RetainedOfferSearch complete = search(RetainedOfferSearch.MAX_WORK);
        assertEquals(1, complete.find(Square.C4).size());
        assertTrue(complete.workUsed() < RetainedOfferSearch.MAX_WORK);

        int limit = complete.workUsed() - 1;
        RetainedOfferSearch limited = search(limit);
        assertTrue(limited.find(Square.C4).isEmpty());
        assertEquals(limit, limited.workUsed());
        assertTrue(limited.find(Square.C4).isEmpty());
        assertEquals(limit, limited.workUsed());
    }

    @Test
    void budgetIsSharedAcrossSearchesNotRefilledPerTarget() throws Exception {
        RetainedOfferSearch reference = search(RetainedOfferSearch.MAX_WORK);
        var evidence = reference.find(Square.C4);
        RetainedOfferSearch exact = search(reference.workUsed());
        assertEquals(evidence, exact.find(Square.C4));
        assertTrue(exact.find(Square.C4).isEmpty());
        assertEquals(reference.workUsed(), exact.workUsed());
        assertTrue(search(0).find(Square.C4).isEmpty());
    }

    @Test
    void jobCancellationPropagatesWithoutStartingSearch() throws Exception {
        RetainedOfferSearch search = search(RetainedOfferSearch.MAX_WORK);
        ReviewExecution execution = new ReviewExecution();
        try (ReviewExecution ignored = execution.attach()) {
            execution.cancel();
            assertThrows(InterruptedException.class, () -> search.find(Square.C4));
            assertEquals(0, search.workUsed());
        }
    }

    @Test
    void interruptionInAcceptanceBranchRestoresBoardsAndPropagates() throws Exception {
        RetainedOfferSearch search = search(RetainedOfferSearch.MAX_WORK);
        AtomicInteger checkpoints = new AtomicInteger();
        try (var checkpoint = mockStatic(ReviewExecution.class)) {
            checkpoint.when(ReviewExecution::checkpoint).thenAnswer(invocation -> {
                if (checkpoints.incrementAndGet() == 10) throw new InterruptedException("Cancelled in branch");
                return null;
            });
            assertThrows(InterruptedException.class, () -> search.find(Square.C4));
        }
        // Reusing this job-local object here checks every applied move was undone.
        assertEquals(search(RetainedOfferSearch.MAX_WORK).find(Square.C4), search.find(Square.C4));
    }

    @Test
    void threadInterruptionStopsDetectionAndPreservesInterruptFlag() throws Exception {
        var material = new MaterialEvaluationService();
        var detection = new SacrificeDetectionService(new StaticExchangeService(material), material);
        var move = rfe1();
        assertFalse(Thread.currentThread().isInterrupted());
        try {
            Thread.currentThread().interrupt();
            assertThrows(InterruptedException.class, () -> detection.detectSacrifices(move));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
