import { Injectable, signal, inject } from '@angular/core';
import { CoachApiService } from '../api/coach-api.service';
import { JobStatusResponse, ReviewResult } from '../api/api.types';
import { timer, switchMap, takeWhile, catchError, of, Subject, takeUntil } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class ReviewStore {
    private api = inject(CoachApiService);

    jobId=  signal<string | null>(null);
    status= signal<'idle' | 'queued' | 'running' | 'completed' | 'failed'>('idle');
    result= signal<ReviewResult | null>(null)
    errorMsg= signal<string | null>(null);

    private stopPolling$!: Subject<void>;

    startAnalysis(pgn: string, depth: number){
        this.stopPolling$ = new Subject<void>();
        this.status.set('running');
        this.errorMsg.set(null);
        this.result.set(null);

        this.api.startReviewJob(pgn,depth).subscribe({
            next: (res)=>{
                this.jobId.set(res.jobId);
                this.pollJobStatus(res.jobId);
            },
            error: (err)=> this.handleError(err)
        });
    }

    private pollJobStatus(jobId: string) {
        timer(0, 1500).pipe( // 1.5s pour être gentil avec le backend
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
            
            // Mapper le statut du backend vers notre statut local
            if (res.state === 'SUCCEEDED') {
            this.status.set('completed');
            this.fetchResult(jobId); 
            }
             else if (res.state === 'FAILED' || res.state === 'CANCELLED' || res.state === 'TIMED_OUT')  {
            this.status.set('failed');
            this.errorMsg.set('The analysis was cancelled or failed on the server.');

            } else {
            this.status.set('running');
            }
        }
        });
    }

    private fetchResult(jobId: string){
        this.api.getJobResult(jobId).subscribe({
            next: (result)=> this.result.set(result),
            error: (err) => this.handleError(err)
        });
    }

    cancelAnalysis(){
        const id= this.jobId();
        if(!id) return; 

        this.stopPolling$.next();
        this.api.cancelJob(id);
        this.status.set('idle');
    }

    private handleError(err : any){
        this.status.set('failed');
        const msg= err.error?.message || err.error?.code || err.message || "Uknown error";
        this.errorMsg.set(msg);
    }
}