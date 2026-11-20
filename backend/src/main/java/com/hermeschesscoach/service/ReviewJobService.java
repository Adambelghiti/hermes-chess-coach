package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.async.DeferredResult;
import io.micrometer.core.instrument.MeterRegistry;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;

@Service
public class ReviewJobService implements AutoCloseable {
    private final GameReviewService review;
    private final ThreadPoolExecutor workers;
    private final ScheduledThreadPoolExecutor timer;
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final Set<Job> active = new HashSet<>();
    private final long deadlineMillis;
    private final long retentionNanos;
    private final int maxJobs;
    private final int maxPerCaller;
    private boolean closed;
    private volatile MeterRegistry metrics;

    @Autowired
    public void observe(MeterRegistry registry) {
        metrics = registry;
        registry.gauge("hermes.review.active", this, ReviewJobService::activeCount);
        registry.gauge("hermes.review.retained", this, ReviewJobService::retainedCount);
        registry.gauge("hermes.review.queued", workers, pool -> pool.getQueue().size());
        registry.gauge("hermes.review.running", workers, ThreadPoolExecutor::getActiveCount);
    }

    private synchronized int activeCount() { return active.size(); }
    private synchronized int retainedCount() { return jobs.size(); }

    @Autowired
    public ReviewJobService(GameReviewService review,
            @Value("${review.jobs.workers:2}") int concurrency,
            @Value("${review.jobs.queue-capacity:8}") int queueCapacity,
            @Value("${review.jobs.deadline-millis:120000}") long deadlineMillis,
            @Value("${review.jobs.max-retained:100}") int maxJobs,
            @Value("${review.jobs.retention-millis:600000}") long retentionMillis,
            @Value("${review.jobs.max-active-per-caller:2}") int maxPerCaller) {
        if (concurrency < 1 || queueCapacity < 1 || deadlineMillis < 1
                || maxJobs < 1 || retentionMillis < 1 || maxPerCaller < 1) {
            throw new IllegalArgumentException("Review job limits must be positive");
        }
        this.review = review;
        this.deadlineMillis = deadlineMillis;
        this.retentionNanos = TimeUnit.MILLISECONDS.toNanos(retentionMillis);
        this.maxJobs = maxJobs;
        this.maxPerCaller = maxPerCaller;
        workers = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), Thread.ofPlatform().name("review-worker-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
        timer = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name("review-deadline-", 0).factory());
        timer.setRemoveOnCancelPolicy(true);
        timer.scheduleWithFixedDelay(this::purge, Math.min(retentionMillis, 60000),
                Math.min(retentionMillis, 60000), TimeUnit.MILLISECONDS);
    }

    /** Trusted in-process constructor; HTTP uses the configured per-caller quota. */
    public ReviewJobService(GameReviewService review, int concurrency, int queueCapacity,
            long deadlineMillis, int maxJobs, long retentionMillis) {
        this(review, concurrency, queueCapacity, deadlineMillis, maxJobs, retentionMillis, Integer.MAX_VALUE);
    }

    public ReviewJobResponse submit(GameReviewRequest request) {
        return submit(request, System.nanoTime());
    }

    public ReviewJobResponse submit(GameReviewRequest request, long startedNanos) {
        int depth = ReviewRequestValidation.depth(request);
        Job job;
        ReviewJobResponse response;
        synchronized (this) {
            purge();
            if (closed) throw failure(503, "REVIEW_UNAVAILABLE", "Review jobs are unavailable");
            checkCallerQuota();
            // Retention pressure is resolved by evicting a terminal record. Only
            // retained work counts: synchronous reviews are active but never stored.
            if (jobs.size() >= maxJobs && !hasTerminalJob())
                throw failure(503, "REVIEW_JOB_CAPACITY", "Review job retention capacity reached");
            job = new Job(deadlineMillis, startedNanos);
            job.task = new FutureTask<>(() -> { run(job, request.pgn(), depth); return null; });
            jobs.put(job.id, job);
            enqueue(job);
            evictOldestTerminal();
            response = snapshot(job);
        }
        settle(job);
        return response;
    }

    /**
     * Runs a review through the same bounded queue and whole-request deadline as a job,
     * but returns the original payload and keeps no retained job record.
     */
    public DeferredResult<GameAnalysisResponse> analyze(GameReviewRequest request) {
        return analyze(request, System.nanoTime());
    }

    /** @param startedNanos when the HTTP request arrived, so admission waits count. */
    public DeferredResult<GameAnalysisResponse> analyze(GameReviewRequest request, long startedNanos) {
        int depth = ReviewRequestValidation.depth(request);
        Job job = new Job(deadlineMillis, startedNanos);
        synchronized (this) {
            if (closed) throw failure(503, "REVIEW_UNAVAILABLE", "Review jobs are unavailable");
            checkCallerQuota();
            job.response = new DeferredResult<>(job.remainingMillis());
            job.response.onTimeout(() -> timeout(job));
            job.response.onError(error -> disconnect(job));
            job.response.onCompletion(() -> disconnect(job));
            job.task = new FutureTask<>(() -> { run(job, request.pgn(), depth); return null; });
            enqueue(job);
        }
        settle(job);
        return job.response;
    }

    public ReviewJobResponse status(String id) {
        Job job;
        ReviewJobResponse response;
        synchronized (this) {
            job = find(id);
            response = snapshot(job);
        }
        settle(job);
        return response;
    }

    public GameAnalysisResponse result(String id) {
        Job job;
        ReviewJobState state;
        GameAnalysisResponse result;
        ReviewErrorResponse error;
        synchronized (this) {
            job = find(id);
            state = job.state;
            result = job.result;
            error = job.error;
        }
        settle(job);
        if (state == ReviewJobState.SUCCEEDED) return result;
        if (error != null) throw new ReviewJobException(error);
        throw failure(409, "JOB_NOT_READY", "Review job is not complete");
    }

    public ReviewJobResponse cancel(String id) {
        Job job;
        ReviewJobResponse response;
        synchronized (this) {
            job = find(id);
            stop(job, ReviewJobState.CANCELLED,
                    new ReviewErrorResponse(409, "JOB_CANCELLED", "Review job was cancelled"));
            response = snapshot(job);
        }
        settle(job);
        return response;
    }

    private void enqueue(Job job) {
        expire(job);
        if (job.state.terminal()) return;
        active.add(job);
        try {
            workers.execute(job.task);
            job.timeout = timer.schedule(() -> timeout(job),
                    Math.max(0, job.deadlineNanos - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (RejectedExecutionException exception) {
            jobs.remove(job.id);
            active.remove(job);
            job.task.cancel(true);
            workers.remove(job.task);
            throw failure(503, "REVIEW_QUEUE_FULL", "Review job queue is full");
        }
    }

    private void run(Job job, String pgn, int depth) {
        boolean started;
        synchronized (this) {
            expire(job);
            started = !job.state.terminal();
            if (started) {
                job.state = ReviewJobState.RUNNING;
                job.startedAt = Instant.now();
            }
        }
        if (!started) {
            settle(job);
            return;
        }
        try (ReviewExecution ignored = job.execution.attach()) {
            ReviewExecution.checkpoint();
            GameAnalysisResponse result = review.analyzeGame(pgn, depth);
            synchronized (this) {
                expire(job);
                if (!job.state.terminal()) {
                    job.result = result;
                    finish(job, ReviewJobState.SUCCEEDED, null);
                }
            }
        } catch (Throwable exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            synchronized (this) {
                expire(job);
                if (!job.state.terminal()) {
                    ReviewErrorResponse error = ReviewErrors.from(exception);
                    finish(job, error.status() == 504 ? ReviewJobState.TIMED_OUT : ReviewJobState.FAILED, error);
                }
            }
            if (exception instanceof Error error) throw error;
        } finally {
            settle(job);
        }
    }

    private void timeout(Job job) {
        synchronized (this) {
            stop(job, ReviewJobState.TIMED_OUT,
                    new ReviewErrorResponse(504, "JOB_TIMEOUT", "Review job deadline exceeded"));
        }
        settle(job);
    }

    private void disconnect(Job job) {
        synchronized (this) {
            stop(job, ReviewJobState.CANCELLED,
                    new ReviewErrorResponse(503, "ENGINE_UNAVAILABLE", "Chess engine is unavailable"));
        }
        settle(job);
    }

    private void expire(Job job) {
        if (!job.state.terminal() && System.nanoTime() - job.deadlineNanos >= 0)
            stop(job, ReviewJobState.TIMED_OUT,
                    new ReviewErrorResponse(504, "JOB_TIMEOUT", "Review job deadline exceeded"));
    }

    private void stop(Job job, ReviewJobState state, ReviewErrorResponse error) {
        if (job.state.terminal()) return;
        job.stopRequested = true;
        finish(job, state, error);
    }

    private void finish(Job job, ReviewJobState state, ReviewErrorResponse error) {
        job.state = state;
        job.error = error;
        job.finishedAt = Instant.now();
        job.finishedNanos = System.nanoTime();
        if (metrics != null) metrics.timer("hermes.review.duration", "state", state.name())
                .record(Math.max(0, job.finishedNanos - job.arrivalNanos), TimeUnit.NANOSECONDS);
        if (job.timeout != null) job.timeout.cancel(false);
        active.remove(job);
    }

    /**
     * Applies terminal side effects exactly once, outside the lifecycle monitor:
     * interrupting a worker, killing native processes and completing a deferred
     * response can all block or re-enter callbacks that need this monitor.
     */
    private void settle(Job job) {
        synchronized (this) {
            if (!job.state.terminal() || job.settled) return;
            job.settled = true;
        }
        if (job.stopRequested) {
            job.task.cancel(true);
            workers.remove(job.task);
            job.execution.cancel();
        }
        if (job.response != null) {
            if (job.error == null) job.response.setResult(job.result);
            else job.response.setErrorResult(new ReviewJobException(job.error));
        }
    }

    private Job find(String id) {
        purge();
        Job job = jobs.get(id);
        if (job == null) throw failure(404, "JOB_NOT_FOUND", "Review job was not found");
        if (!job.owner.equals(caller())) throw failure(403, "JOB_FORBIDDEN", "Review job belongs to another caller");
        expire(job);
        return job;
    }

    private void checkCallerQuota() {
        String owner = caller();
        if (active.stream().filter(job -> job.owner.equals(owner)).count() >= maxPerCaller)
            throw failure(429, "CALLER_JOB_QUOTA", "Caller active review quota exceeded");
    }

    private static String caller() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        // Reserved identity for trusted direct Java callers/tests; never reachable through secured HTTP.
        if (auth == null) return "@internal";
        if (!auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken)
            throw new ReviewJobException(new ReviewErrorResponse(401, "UNAUTHORIZED", "Authentication required"));
        return auth.getName();
    }

    private synchronized void purge() {
        long now = System.nanoTime();
        jobs.values().removeIf(job -> job.state.terminal() && now - job.finishedNanos >= retentionNanos);
    }

    private boolean hasTerminalJob() {
        for (Job job : jobs.values()) if (job.state.terminal()) return true;
        return false;
    }

    /**
     * Evicts the oldest finished records when a submission would exceed the
     * retention bound. Active work is never evicted: admission above guarantees
     * that a terminal record exists whenever this method has work to do.
     */
    private void evictOldestTerminal() {
        while (jobs.size() > maxJobs) {
            Job oldest = null;
            for (Job candidate : jobs.values()) {
                if (!candidate.state.terminal()) continue;
                if (oldest == null || candidate.finishedNanos < oldest.finishedNanos) oldest = candidate;
            }
            if (oldest == null) return; // only active records remain; they stay retrievable
            jobs.remove(oldest.id);
        }
    }

    private ReviewJobResponse snapshot(Job job) {
        return new ReviewJobResponse(job.id, job.state, job.submittedAt, job.startedAt,
                job.finishedAt, job.deadlineAt, job.error);
    }

    private ReviewJobException failure(int status, String code, String message) {
        if (metrics != null && (status == 429 || status == 503)) metrics.counter("hermes.review.rejected", "code", code).increment();
        return new ReviewJobException(new ReviewErrorResponse(status, code, message));
    }

    @Override
    @PreDestroy
    public void close() {
        Set<Job> stopping;
        synchronized (this) {
            if (closed) return;
            closed = true;
            stopping = Set.copyOf(active);
            for (Job job : stopping) {
                stop(job, ReviewJobState.CANCELLED,
                        new ReviewErrorResponse(409, "JOB_CANCELLED", "Review job was cancelled"));
            }
            timer.shutdownNow();
        }
        stopping.forEach(this::settle);
        workers.shutdownNow();
        try { workers.awaitTermination(3, TimeUnit.SECONDS); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
    }

    private static final class Job {
        final String owner = caller();
        final String id = UUID.randomUUID().toString();
        final Instant submittedAt = Instant.now();
        final Instant deadlineAt;
        final long deadlineNanos;
        final long arrivalNanos;
        final ReviewExecution execution = new ReviewExecution();
        ReviewJobState state = ReviewJobState.QUEUED;
        Instant startedAt;
        Instant finishedAt;
        long finishedNanos;
        GameAnalysisResponse result;
        ReviewErrorResponse error;
        FutureTask<Void> task;
        ScheduledFuture<?> timeout;
        DeferredResult<GameAnalysisResponse> response;
        boolean stopRequested;
        boolean settled;

        Job(long deadlineMillis) {
            this(deadlineMillis, System.nanoTime());
        }

        Job(long deadlineMillis, long startedNanos) {
            arrivalNanos = startedNanos;
            deadlineNanos = startedNanos + TimeUnit.MILLISECONDS.toNanos(deadlineMillis);
            deadlineAt = submittedAt.plusNanos(Math.max(0, deadlineNanos - System.nanoTime()));
        }

        /** Container timeout is a backstop; the admission timer owns the real deadline. */
        long remainingMillis() {
            long remaining = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
            return Math.max(1, remaining) + 1000;
        }
    }
}
