package com.hermeschesscoach.service;

import java.util.HashSet;
import java.util.Set;

/** Job-local cancellation, including native pipe reads that ignore thread interruption. */
public final class ReviewExecution implements AutoCloseable {
    private static final ThreadLocal<ReviewExecution> CURRENT = new ThreadLocal<>();
    private final Set<Process> processes = new HashSet<>();
    private volatile boolean cancelled;

    public ReviewExecution attach() {
        CURRENT.set(this);
        return this;
    }

    public static void checkpoint() throws InterruptedException {
        ReviewExecution execution = CURRENT.get();
        if (Thread.currentThread().isInterrupted() || (execution != null && execution.cancelled)) {
            throw new InterruptedException("Review cancelled");
        }
    }

    public static void register(Process process) throws InterruptedException {
        ReviewExecution execution = CURRENT.get();
        if (execution != null) {
            synchronized (execution) {
                if (execution.cancelled) {
                    process.destroyForcibly();
                    throw new InterruptedException("Review cancelled");
                }
                execution.processes.add(process);
            }
        }
        checkpoint();
    }

    public static void unregister(Process process) {
        ReviewExecution execution = CURRENT.get();
        if (execution != null) {
            synchronized (execution) { execution.processes.remove(process); }
        }
    }

    public synchronized void cancel() {
        cancelled = true;
        for (Process process : processes) process.destroyForcibly();
    }

    @Override
    public void close() {
        CURRENT.remove();
    }
}
