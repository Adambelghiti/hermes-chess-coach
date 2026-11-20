package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.*;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

@Service
public class ReviewJobService implements AutoCloseable {
    private final GameReviewService review;
    private final ThreadPoolExecutor workers;
    private final ScheduledThreadPoolExecutor timer;
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final long deadlineMillis;
    private final long retentionNanos;
    private final int maxJobs;
    private boolean closed;

    public ReviewJobService(GameReviewService review,
            @Value("${review.jobs.workers:2}") int concurrency,
            @Value("${review.jobs.queue-capacity:8}") int queueCapacity,
            @Value("${review.jobs.deadline-millis:120000}") long deadlineMillis,
            @Value("${review.jobs.max-retained:100}") int maxJobs,
            @Value("${review.jobs.retention-millis:600000}") long retentionMillis) {
        if (concurrency < 1 || queueCapacity < 1 || deadlineMillis < 1
                || maxJobs < 1 || retentionMillis < 1) {
            throw new IllegalArgumentException("Review job limits must be positive");
        }
        this.review = review;
        this.deadlineMillis = deadlineMillis;
        this.retentionNanos = TimeUnit.MILLISECONDS.toNanos(retentionMillis);
        this.maxJobs = maxJobs;
        workers = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), Thread.ofPlatform().name("review-worker-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
        timer = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name("review-deadline-", 0).factory());
        timer.setRemoveOnCancelPolicy(true);
        timer.scheduleWithFixedDelay(this::purge, Math.min(retentionMillis, 60000),
                Math.min(retentionMillis, 60000), TimeUnit.MILLISECONDS);
    }

    public synchronized ReviewJobResponse submit(GameReviewRequest request) {
        int depth = ReviewRequestValidation.depth(request);
        purge();
        if (closed) throw failure(503, "REVIEW_UNAVAILABLE", "Review jobs are unavailable");
        if (jobs.size() >= maxJobs)
            throw failure(503, "REVIEW_JOB_CAPACITY", "Review job retention capacity reached");
        Job job = new Job(deadlineMillis);
        job.task = new FutureTask<>(() -> { run(job, request.pgn(), depth); return null; });
        jobs.put(job.id, job);
        try {
            workers.execute(job.task);
            job.timeout = timer.schedule(() -> timeout(job), deadlineMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException exception) {
            jobs.remove(job.id);
            job.task.cancel(true);
            workers.remove(job.task);
            throw failure(503, "REVIEW_QUEUE_FULL", "Review job queue is full");
        }
        return snapshot(job);
    }

    public synchronized ReviewJobResponse status(String id) {
        return snapshot(find(id));
    }

    public synchronized GameAnalysisResponse result(String id) {
        Job job = find(id);
        if (job.state == ReviewJobState.SUCCEEDED) return job.result;
        if (job.error != null) throw new ReviewJobException(job.error);
        throw failure(409, "JOB_NOT_READY", "Review job is not complete");
    }

    public synchronized ReviewJobResponse cancel(String id) {
        Job job = find(id);
        stop(job, ReviewJobState.CANCELLED,
                new ReviewErrorResponse(409, "JOB_CANCELLED", "Review job was cancelled"));
        return snapshot(job);
    }

    private void run(Job job, String pgn, int depth) {
        synchronized (this) {
            expire(job);
            if (job.state.terminal()) return;
            job.state = ReviewJobState.RUNNING;
            job.startedAt = Instant.now();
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
            synchronized (this) {
                expire(job);
                if (!job.state.terminal()) {
                    ReviewErrorResponse error = ReviewErrors.from(exception);
                    finish(job, error.status() == 504 ? ReviewJobState.TIMED_OUT : ReviewJobState.FAILED, error);
                }
            }
            if (exception instanceof Error error) throw error;
        }
    }

    private synchronized void timeout(Job job) {
        stop(job, ReviewJobState.TIMED_OUT,
                new ReviewErrorResponse(504, "JOB_TIMEOUT", "Review job deadline exceeded"));
    }

    private void expire(Job job) {
        if (!job.state.terminal() && System.nanoTime() - job.deadlineNanos >= 0) timeout(job);
    }

    private void stop(Job job, ReviewJobState state, ReviewErrorResponse error) {
        if (job.state.terminal()) return;
        finish(job, state, error);
        job.execution.cancel();
        job.task.cancel(true);
        workers.remove(job.task);
    }

    private void finish(Job job, ReviewJobState state, ReviewErrorResponse error) {
        job.state = state;
        job.error = error;
        job.finishedAt = Instant.now();
        job.finishedNanos = System.nanoTime();
        if (job.timeout != null) job.timeout.cancel(false);
    }

    private Job find(String id) {
        purge();
        Job job = jobs.get(id);
        if (job == null) throw failure(404, "JOB_NOT_FOUND", "Review job was not found");
        expire(job);
        return job;
    }

    private synchronized void purge() {
        long now = System.nanoTime();
        jobs.values().removeIf(job -> job.state.terminal() && now - job.finishedNanos >= retentionNanos);
    }

    private ReviewJobResponse snapshot(Job job) {
        return new ReviewJobResponse(job.id, job.state, job.submittedAt, job.startedAt,
                job.finishedAt, job.deadlineAt, job.error);
    }

    private ReviewJobException failure(int status, String code, String message) {
        return new ReviewJobException(new ReviewErrorResponse(status, code, message));
    }

    @Override
    @PreDestroy
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
            for (Job job : jobs.values()) {
                stop(job, ReviewJobState.CANCELLED,
                        new ReviewErrorResponse(409, "JOB_CANCELLED", "Review job was cancelled"));
            }
            workers.shutdownNow();
            timer.shutdownNow();
        }
        try { workers.awaitTermination(3, TimeUnit.SECONDS); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
    }

    private static final class Job {
        final String id = UUID.randomUUID().toString();
        final Instant submittedAt = Instant.now();
        final Instant deadlineAt;
        final long deadlineNanos;
        final ReviewExecution execution = new ReviewExecution();
        ReviewJobState state = ReviewJobState.QUEUED;
        Instant startedAt;
        Instant finishedAt;
        long finishedNanos;
        GameAnalysisResponse result;
        ReviewErrorResponse error;
        FutureTask<Void> task;
        ScheduledFuture<?> timeout;

        Job(long deadlineMillis) {
            deadlineAt = submittedAt.plusMillis(deadlineMillis);
            deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis);
        }
    }
}
