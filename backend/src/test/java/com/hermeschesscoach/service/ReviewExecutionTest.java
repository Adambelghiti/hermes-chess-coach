package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewExecutionTest {

    @Test
    void cancellationDoesNotHoldTheExecutionMonitorWhileTerminating() throws Exception {
        ReviewExecution execution = new ReviewExecution();
        Process process = mock(Process.class);
        CountDownLatch destroying = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(process.destroyForcibly()).thenAnswer(invocation -> {
            destroying.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return process;
        });

        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> registering = threads.submit(() -> {
                try (ReviewExecution ignored = execution.attach()) {
                    ReviewExecution.register(process);
                }
                return null;
            });
            registering.get(2, TimeUnit.SECONDS);

            Future<?> cancelling = threads.submit(execution::cancel);
            assertTrue(destroying.await(2, TimeUnit.SECONDS));

            // A worker must still be able to unregister/register while the OS call blocks.
            Future<?> unregistering = threads.submit(() -> {
                try (ReviewExecution ignored = execution.attach()) {
                    ReviewExecution.unregister(process);
                }
                return null;
            });
            unregistering.get(1, TimeUnit.SECONDS);
            assertFalse(cancelling.isDone(), "Cancellation should still be terminating the process");

            release.countDown();
            cancelling.get(2, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }
    }

    @Test
    void registeringAfterCancellationTerminatesOutsideTheMonitor() throws Exception {
        ReviewExecution execution = new ReviewExecution();
        execution.cancel();
        Process process = mock(Process.class);
        CountDownLatch destroying = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(process.destroyForcibly()).thenAnswer(invocation -> {
            destroying.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return process;
        });

        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> registering = threads.submit(() -> {
                try (ReviewExecution ignored = execution.attach()) {
                    assertThrows(InterruptedException.class, () -> ReviewExecution.register(process));
                }
                return null;
            });
            assertTrue(destroying.await(2, TimeUnit.SECONDS));

            Future<?> locking = threads.submit(() -> {
                synchronized (execution) { return null; }
            });
            locking.get(1, TimeUnit.SECONDS);

            release.countDown();
            registering.get(2, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }
    }
}
