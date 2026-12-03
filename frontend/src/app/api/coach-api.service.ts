import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  CoachStatus,
  JobStatusResponse,
  PlayerArchives,
  PlayerGames,
  PlayerProfile,
  ReviewJobResponse,
  ReviewResult,
} from './api.types';
import { SKIP_AUTH_REDIRECT } from '../core/auth.interceptor';

@Injectable({ providedIn: 'root' })
export class CoachApiService {
  private http = inject(HttpClient);
  private baseUrl = '/api';

  /**
   * The connect screen calls this with a candidate token, so a 401 must be
   * reported to that screen instead of triggering a global redirect.
   */
  checkStatus(): Observable<CoachStatus> {
    return this.http.get<CoachStatus>(`${this.baseUrl}/coach/status`, {
      context: new HttpContext().set(SKIP_AUTH_REDIRECT, true),
    });
  }

  startReviewJob(pgn: string, depth: number): Observable<ReviewJobResponse> {
    const body = { pgn, depth };
    return this.http.post<ReviewJobResponse>(`${this.baseUrl}/reviews/jobs`, body);
  }

  getJobStatus(jobId: string): Observable<JobStatusResponse> {
    return this.http.get<JobStatusResponse>(`${this.baseUrl}/reviews/jobs/${jobId}`);
  }

  getJobResult(jobId: string): Observable<ReviewResult> {
    return this.http.get<ReviewResult>(`${this.baseUrl}/reviews/jobs/${jobId}/result`);
  }

  /**
   * Returns the terminal snapshot the server actually reached. Cancellation is
   * idempotent, so a job that finished first comes back as SUCCEEDED with its
   * result still available.
   */
  cancelJob(jobId: string): Observable<ReviewJobResponse> {
    return this.http.delete<ReviewJobResponse>(
      `${this.baseUrl}/reviews/jobs/${jobId}`,
    );
  }

  getPlayer(username: string): Observable<PlayerProfile> {
    return this.http.get<PlayerProfile>(
      `${this.baseUrl}/players/${encodeURIComponent(username)}`,
    );
  }

  getPlayerArchives(username: string): Observable<PlayerArchives> {
    return this.http.get<PlayerArchives>(
      `${this.baseUrl}/players/${encodeURIComponent(username)}/archives`,
    );
  }

  getPlayerGames(
    username: string,
    year: number,
    month: number,
  ): Observable<PlayerGames> {
    return this.http.get<PlayerGames>(
      `${this.baseUrl}/players/${encodeURIComponent(username)}/games/${year}/${month}`,
    );
  }
}
