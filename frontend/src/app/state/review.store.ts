import { Injectable, signal, inject } from '@angular/core';
import { CoachApiService } from '../api/coach-api.service';
import { JobStatusResponse, ReviewError, ReviewJobResponse, ReviewResult } from '../api/api.types';
import { Observable, Subscription, timer, exhaustMap, takeWhile, catchError, of, tap, throwError } from 'rxjs';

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

  jobId = signal<string | null>(null);
  status = signal<ReviewStatus>('idle');
  result = signal<ReviewResult | null>(null);
  errorMsg = signal<string | null>(null);

  private pollSubscription?: Subscription;
  private pollingJobId: string | null = null;
  private cancelPending = false;

  /**
   * Submits a job and starts polling. Returns the submission observable so the
   * caller can navigate to the real job id instead of guessing with a timer.
   */
  startAnalysis(pgn: string, depth: number): Observable<ReviewJobResponse> {
    this.cancelPending = false;
    this.stopPolling();
    this.jobId.set(null);
    this.status.set('submitting');
    this.errorMsg.set(null);
    this.result.set(null);

    return this.api.startReviewJob(pgn, depth).pipe(
      tap((res) => {
        this.jobId.set(res.id);
        this.status.set('queued');
        this.pollJobStatus(res.id);
      }),
      catchError((err) => {
        this.handleError(err);
        return throwError(() => err);
      })
    );
  }

  private pollJobStatus(jobId: string) {
    this.stopPolling();
    this.pollingJobId = jobId;

    this.pollSubscription = timer(0, 1500).pipe(
      exhaustMap(() => this.api.getJobStatus(jobId)),
      takeWhile((res: JobStatusResponse) => res.state === 'QUEUED' || res.state === 'RUNNING', true),
      catchError((err) => {
        this.handleError(err);
        return of(null);
      })
    ).subscribe({
      next: (res) => {
        if (!res) return;

        switch (res.state) {
          case 'SUCCEEDED':
            this.pollingJobId = null;
            this.status.set('completed');
            this.fetchResult(jobId);
            break;
          case 'TIMED_OUT':
            this.pollingJobId = null;
            this.status.set('timed_out');
            this.errorMsg.set('The analysis timed out on the server.');
            break;
          case 'CANCELLED':
            this.pollingJobId = null;
            this.status.set('cancelled');
            this.errorMsg.set('The analysis was cancelled.');
            break;
          case 'FAILED':
            this.pollingJobId = null;
            this.status.set('failed');
            this.errorMsg.set(this.explain(res.error, 'The analysis failed on the server.'));
            break;
          default:
            this.status.set('running');
        }
      }
    });
  }

  private fetchResult(jobId: string) {
    this.api.getJobResult(jobId).subscribe({
      next: (result) => this.result.set(result),
      error: (err) => this.handleError(err)
    });
  }

  /**
   * Stops the active stream and asks the server to cancel. A finished job is
   * left untouched so its result is not lost.
   */
  cancelAnalysis() {
    const id = this.jobId();
    if (!id || this.cancelPending) return;

    const current = this.status();
    if (current !== 'submitting' && current !== 'queued' && current !== 'running') {
      return;
    }

    this.cancelPending = true;
    this.stopPolling();
    this.api.cancelJob(id).subscribe({
      next: () => {
        this.cancelPending = false;
        // A new analysis may have replaced this job while the request was in flight.
        if (this.jobId() !== id) return;
        this.status.set('cancelled');
        this.errorMsg.set('The analysis was cancelled.');
      },
      error: (err) => {
        this.cancelPending = false;
        if (this.jobId() !== id) return;
        this.handleError(err);
      }
    });
  }

  private stopPolling() {
    this.pollSubscription?.unsubscribe();
    this.pollSubscription = undefined;
    this.pollingJobId = null;
  }

  private handleError(err: any) {
    this.status.set('failed');
    this.errorMsg.set(this.explain(err?.error, 'An error occurred during analysis.'));
  }

  /**
   * The backend reports failures as {status, code, message}; older/plain
   * responses may be text. Always render a string, never an object.
   */
  private explain(reason: unknown, fallback: string): string {
    if (typeof reason === 'string' && reason.trim()) return reason;

    const error = (reason && typeof reason === 'object' ? reason : {}) as Partial<ReviewError>;
    const message = typeof error.message === 'string' && error.message.trim()
      ? error.message
      : fallback;

    if (error.code === 'ENGINE_UNAVAILABLE') {
      return `${message} Set STOCKFISH_PATH to your Stockfish binary and restart the backend.`;
    }

    return message;
  }

  /**
   * Re-attaches to a job by id, e.g. after a refresh. If the store is already
   * polling that same job, this is a no-op so navigation does not duplicate
   * requests.
   */
  resumeAnalysis(jobId: string) {
    if (this.pollingJobId === jobId && this.pollSubscription && !this.pollSubscription.closed) {
      return;
    }

    this.jobId.set(jobId);
    this.status.set('queued');
    this.errorMsg.set(null);
    this.result.set(null);
    this.cancelPending = false;
    this.pollJobStatus(jobId);
  }
}
