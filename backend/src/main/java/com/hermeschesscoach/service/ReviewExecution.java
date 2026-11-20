package com.hermeschesscoach.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
            boolean cancelled;
            synchronized (execution) {
                cancelled = execution.cancelled;
                if (!cancelled) execution.processes.add(process);
            }
            if (cancelled) {
                // Native termination may block on the OS; never hold the monitor here.
                process.destroyForcibly();
                throw new InterruptedException("Review cancelled");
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

    public void cancel() {
        List<Process> terminating;
        synchronized (this) {
            cancelled = true;
            if (processes.isEmpty()) return;
            terminating = new ArrayList<>(processes);
            processes.clear();
        }
        // Process destruction can block; run it after releasing the shared monitor.
        for (Process process : terminating) process.destroyForcibly();
    }

    @Override
    public void close() {
        CURRENT.remove();
    }
}
