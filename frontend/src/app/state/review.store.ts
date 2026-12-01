import { Injectable, signal, inject } from '@angular/core';
import { CoachApiService } from '../api/coach-api.service';
import { JobStatusResponse, ReviewError, ReviewResult } from '../api/api.types';
import { timer, switchMap, takeWhile, catchError, of, Subject, takeUntil } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class ReviewStore {
  private api = inject(CoachApiService);

  jobId = signal<string | null>(null);
  status = signal<'idle' | 'submitting' | 'queued' | 'running' | 'completed' | 'failed' | 'timed_out'>('idle');
  result = signal<ReviewResult | null>(null);
  errorMsg = signal<string | null>(null);

  // On ne crée pas le Subject ici, on le fera à chaque analyse
  private stopPolling$!: Subject<void>; 

  startAnalysis(pgn: string, depth: number) {
    this.stopPolling$ = new Subject<void>(); // NOUVEAU SUBJECT À CHAQUE FOIS
    this.status.set('submitting');
    this.errorMsg.set(null);
    this.result.set(null);

    this.api.startReviewJob(pgn, depth).subscribe({
      next: (res) => {
        this.jobId.set(res.id); 
        this.status.set('queued');
        this.pollJobStatus(res.id);
      },
      error: (err) => this.handleError(err)
    });
  }

  private pollJobStatus(jobId: string) {
    timer(0, 1500).pipe(
      takeUntil(this.stopPolling$),
      switchMap(() => this.api.getJobStatus(jobId)),
      takeWhile((res: JobStatusResponse) => res.state === 'QUEUED' || res.state === 'RUNNING', true),
      catchError((err) => {
        this.handleError(err);
        return of(null);
      })
    ).subscribe({
      next: (res) => {
        if (!res) return;
        
        if (res.state === 'SUCCEEDED') {
          this.status.set('completed');
          this.fetchResult(jobId);
        } else if (res.state === 'TIMED_OUT') {
          this.status.set('timed_out');
          this.errorMsg.set('The analysis timed out on the server.');
        } else if (res.state === 'FAILED' || res.state === 'CANCELLED') {
          this.status.set('failed');
          this.errorMsg.set(this.explain(res.error, 'The analysis was cancelled or failed.'));
        } else {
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

  cancelAnalysis() {
    const id = this.jobId();
    if (!id) return;
    
    this.stopPolling$.next(); // Arrête le flux
    this.api.cancelJob(id).subscribe();
    this.status.set('idle');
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
  resumeAnalysis(jobId: string){
    this.jobId.set(jobId);
    this.status.set('queued');
    this.errorMsg.set(null);
    this.pollJobStatus(jobId);
  }
}
