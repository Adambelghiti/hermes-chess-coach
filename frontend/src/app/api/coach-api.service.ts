import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ReviewJobResponse, JobStatusResponse, ReviewResult } from './api.types';

@Injectable({ providedIn: 'root' })
export class CoachApiService {

    private http= inject(HttpClient);
    private baseUrl= '/api';

    checkStatus(): Observable<any>{
        return this.http.get(`${this.baseUrl}/coach/status`);
    }

    startReviewJob(pgn: string, depth: number): Observable<ReviewJobResponse>{
        const body= { pgn, depth};
        return this.http.post<ReviewJobResponse>(`${this.baseUrl}/reviews/jobs`, body);
    }

    getJobStatus(jobId: string): Observable<JobStatusResponse>{
        return this.http.get<JobStatusResponse>(`${this.baseUrl}/reviews/jobs/${jobId}`);
    }

    getJobResult(jobId: string): Observable<ReviewResult>{
        return this.http.get<ReviewResult>(`${this.baseUrl}/reviews/jobs/${jobId}/result`);
    }

    cancelJob(jobId: string): Observable<void>{
        return this.http.delete<void>(`${this.baseUrl}/reviews/jobs/${jobId}`);
    }
}