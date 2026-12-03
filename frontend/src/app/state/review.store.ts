import { Injectable, signal, inject } from '@angular/core';
import { CoachApiService } from '../api/coach-api.service';
import {
  JobStatusResponse,
  ReviewError,
  ReviewJobResponse,
  ReviewJobState,
  ReviewResult,
} from '../api/api.types';
import {
  Observable,
  Subscription,
  timer,
  exhaustMap,
  takeWhile,
  catchError,
  of,
  tap,
  throwError,
  EMPTY,
} from 'rxjs';
import { isRetryableError, toApiError } from '../core/http-errors';
import { RecentAnalysesStore } from './recent-analyses.store';

export type ReviewStatus =
  | 'idle'
  | 'submitting'
  | 'queued'
  | 'running'
  | 'completed'
  | 'failed'
  | 'timed_out'
  | 'cancelled';

@Injectable({ providedIn: 'root' })
export class ReviewStore {
  private api = inject(CoachApiService);
  private recent = inject(RecentAnalysesStore);

  private static readonly MAX_POLL_RETRIES = 5;

  jobId = signal<string | null>(null);
  status = signal<ReviewStatus>('idle');
  result = signal<ReviewResult | null>(null);
  errorMsg = signal<string | null>(null);
  /** True while polling is waiting to retry a transient network/overload error. */
  retrying = signal(false);

  private pollSubscription?: Subscription;
  private pollingJobId: string | null = null;
  private cancelPending = false;
  /** A cancel was requested while the submission POST was still in flight. */
  private cancelRequested = false;

  /**
   * Submits a job and starts polling. Returns the submission observable so the
   * caller can navigate to the real job id instead of guessing with a timer.
   */
  startAnalysis(pgn: string, depth: number): Observable<ReviewJobResponse> {
    this.cancelPending = false;
    this.cancelRequested = false;
    this.stopPolling();
    this.jobId.set(null);
    this.status.set('submitting');
    this.errorMsg.set(null);
    this.result.set(null);
    this.retrying.set(false);

    return this.api.startReviewJob(pgn, depth).pipe(
      tap((res) => {
        this.jobId.set(res.id);
        this.status.set('queued');
        this.recent.add({ id: res.id, pgn });

        // The user pressed Cancel before the server returned the id.
        if (this.cancelRequested) {
          this.cancelRequested = false;
          this.cancelAnalysis();
          return;
        }

        this.pollJobStatus(res.id);
      }),
      catchError((err) => {
        this.cancelRequested = false;
        this.handleError(err);
        return throwError(() => err);
      }),
    );
  }

  private pollJobStatus(jobId: string) {
    this.stopPolling();
    this.pollingJobId = jobId;
    this.retrying.set(false);

    let consecutiveErrors = 0;
    let blockedUntil = 0;

    this.pollSubscription = timer(0, 1500)
      .pipe(
        exhaustMap(() => {
          // Honour a Retry-After delay without issuing more requests.
          if (Date.now() < blockedUntil) {
            return of(null);
          }

          return this.api.getJobStatus(jobId).pipe(
            tap(() => {
              consecutiveErrors = 0;
              blockedUntil = 0;
              this.retrying.set(false);
            }),
            catchError((err) => {
              if (
                isRetryableError(err) &&
                consecutiveErrors < ReviewStore.MAX_POLL_RETRIES
              ) {
                consecutiveErrors++;
                const info = toApiError(err);
                const waitSeconds =
                  info.retryAfterSeconds ?? Math.min(30, 2 ** consecutiveErrors);
                blockedUntil = Date.now() + waitSeconds * 1000;
                this.retrying.set(true);
                return of(null);
              }
              return throwError(() => err);
            }),
          );
        }),
        takeWhile(
          (res) =>
            res === null || res.state === 'QUEUED' || res.state === 'RUNNING',
          true,
        ),
        catchError((err) => {
          this.retrying.set(false);
          this.handleError(err);
          return EMPTY;
        }),
      )
      .subscribe({
        next: (res) => {
          if (!res) return;
          this.applyJobOutcome(jobId, res.state, res.error);
        },
      });
  }

  /**
   * Applies a terminal (or still-active) job snapshot. Cancellation can lose a
   * race with completion, so the state returned by the server is authoritative.
   */
  private applyJobOutcome(
    jobId: string,
    state: ReviewJobState,
    error?: ReviewError | null,
  ) {
    switch (state) {
      case 'SUCCEEDED':
        this.pollingJobId = null;
        this.status.set('completed');
        this.errorMsg.set(null);
        this.fetchResult(jobId);
        break;
      case 'TIMED_OUT':
        this.pollingJobId = null;
        this.status.set('timed_out');
        this.errorMsg.set(
          this.explain(error, 'The analysis timed out on the server.'),
        );
        break;
      case 'CANCELLED':
        this.pollingJobId = null;
        this.status.set('cancelled');
        this.errorMsg.set('The analysis was cancelled.');
        break;
      case 'FAILED':
        this.pollingJobId = null;
        this.status.set('failed');
        this.errorMsg.set(
          this.explain(error, 'The analysis failed on the server.'),
        );
        break;
      default:
        this.status.set(state === 'QUEUED' ? 'queued' : 'running');
    }
  }

  private fetchResult(jobId: string) {
    this.api.getJobResult(jobId).subscribe({
      next: (result) => {
        // A newer analysis may have started while this request was in flight.
        if (this.jobId() !== jobId || this.status() !== 'completed') return;
        this.result.set(result);
      },
      error: (err) => {
        if (this.jobId() !== jobId || this.status() !== 'completed') return;
        this.handleError(err);
      },
    });
  }

  /**
   * Stops the active stream and asks the server to cancel. A finished job is
   * left untouched so its result is not lost.
   */
  cancelAnalysis() {
    const current = this.status();
    if (current !== 'submitting' && current !== 'queued' && current !== 'running') {
      return;
    }
    if (this.cancelPending) return;

    const id = this.jobId();
    if (!id) {
      // The submission POST is still in flight; cancel once its id arrives.
      this.cancelRequested = true;
      return;
    }

    this.cancelPending = true;
    this.stopPolling();
    this.api.cancelJob(id).subscribe({
      next: (job) => {
        this.cancelPending = false;
        // A new analysis may have replaced this job while the request was in flight.
        if (this.jobId() !== id) return;
        this.applyJobOutcome(id, job.state, job.error);
      },
      error: (err) => {
        this.cancelPending = false;
        if (this.jobId() !== id) return;
        this.handleError(err);
      },
    });
  }

  private stopPolling() {
    this.pollSubscription?.unsubscribe();
    this.pollSubscription = undefined;
    this.pollingJobId = null;
    this.retrying.set(false);
  }

  private handleError(err: unknown) {
    this.status.set('failed');
    this.errorMsg.set(this.explain(toApiError(err), 'An error occurred during analysis.'));
  }

  /**
   * The backend reports failures as {status, code, message}; older/plain
   * responses may be text. Always render a string, never an object.
   */
  private explain(reason: unknown, fallback: string): string {
    if (typeof reason === 'string' && reason.trim()) return reason;

    const error = (reason && typeof reason === 'object' ? reason : {}) as Partial<ReviewError> & {
      retryAfterSeconds?: number | null;
    };
    const message =
      typeof error.message === 'string' && error.message.trim()
        ? error.message
        : fallback;

    if (error.code === 'ENGINE_UNAVAILABLE') {
      return `${message} Set STOCKFISH_PATH to your Stockfish binary and restart the backend.`;
    }

    if (typeof error.retryAfterSeconds === 'number') {
      return `${message} Try again in ${error.retryAfterSeconds} seconds.`;
    }

    return message;
  }

  /**
   * Re-attaches to a job by id, e.g. after a refresh. If the store is already
   * polling that same job, this is a no-op so navigation does not duplicate
   * requests.
   */
  resumeAnalysis(jobId: string) {
    if (
      this.pollingJobId === jobId &&
      this.pollSubscription &&
      !this.pollSubscription.closed
    ) {
      return;
    }

    this.jobId.set(jobId);
    this.status.set('queued');
    this.errorMsg.set(null);
    this.result.set(null);
    this.cancelPending = false;
    this.cancelRequested = false;
    this.retrying.set(false);
    this.pollJobStatus(jobId);
  }
}
