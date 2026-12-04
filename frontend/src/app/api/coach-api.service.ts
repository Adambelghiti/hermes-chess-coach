import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  CoachAccountsResponse,
  CoachInsights,
  CoachNarrative,
  CoachPuzzleAttempt,
  CoachPuzzlesResponse,
  CoachRefreshStatus,
  CoachStatus,
  JobStatusResponse,
  PlayerArchives,
  PlayerGames,
  PlayerProfile,
  PracticeGame,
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

  getCoachAccounts(): Observable<CoachAccountsResponse> {
    return this.http.get<CoachAccountsResponse>(`${this.baseUrl}/coach/accounts`);
  }

  refreshCoach(): Observable<CoachRefreshStatus> {
    return this.http.post<CoachRefreshStatus>(`${this.baseUrl}/coach/refresh`, {});
  }

  getCoachRefresh(): Observable<CoachRefreshStatus> {
    return this.http.get<CoachRefreshStatus>(`${this.baseUrl}/coach/refresh`);
  }

  getCoachInsights(
    minRating?: number | null,
    maxRating?: number | null,
    date?: string | null,
    trendDays?: number,
  ): Observable<CoachInsights> {
    let params = new HttpParams();
    if (minRating != null) params = params.set('minRating', minRating);
    if (maxRating != null) params = params.set('maxRating', maxRating);
    if (date) params = params.set('date', date);
    if (trendDays != null) params = params.set('trendDays', trendDays);
    return this.http.get<CoachInsights>(`${this.baseUrl}/coach/insights`, { params });
  }

  getCoachPuzzles(
    dueOnly = true,
    limit?: number | null,
    minRating?: number | null,
    maxRating?: number | null,
    date?: string | null,
  ): Observable<CoachPuzzlesResponse> {
    let params = new HttpParams().set('dueOnly', dueOnly);
    if (limit != null) params = params.set('limit', limit);
    if (minRating != null) params = params.set('minRating', minRating);
    if (maxRating != null) params = params.set('maxRating', maxRating);
    if (date) params = params.set('date', date);
    return this.http.get<CoachPuzzlesResponse>(`${this.baseUrl}/coach/puzzles`, { params });
  }

  attemptCoachPuzzle(id: string, uci: string): Observable<CoachPuzzleAttempt> {
    return this.http.post<CoachPuzzleAttempt>(
      `${this.baseUrl}/coach/puzzles/${encodeURIComponent(id)}/attempt`,
      { uci },
    );
  }

  getCoachNarrative(
    minRating?: number | null,
    maxRating?: number | null,
    date?: string | null,
  ): Observable<CoachNarrative> {
    let params = new HttpParams();
    if (minRating != null) params = params.set('minRating', minRating);
    if (maxRating != null) params = params.set('maxRating', maxRating);
    if (date) params = params.set('date', date);
    return this.http.get<CoachNarrative>(`${this.baseUrl}/coach/narrative`, { params });
  }

  startPracticeGame(rating: number, color: 'white' | 'black'): Observable<PracticeGame> {
    return this.http.post<PracticeGame>(`${this.baseUrl}/coach/practice/games`, { rating, color });
  }

  getPracticeGame(id: string): Observable<PracticeGame> {
    return this.http.get<PracticeGame>(
      `${this.baseUrl}/coach/practice/games/${encodeURIComponent(id)}`,
    );
  }

  playPracticeMove(id: string, uci: string): Observable<PracticeGame> {
    return this.http.post<PracticeGame>(
      `${this.baseUrl}/coach/practice/games/${encodeURIComponent(id)}/moves`,
      { uci },
    );
  }

  resignPracticeGame(id: string): Observable<PracticeGame> {
    return this.http.post<PracticeGame>(
      `${this.baseUrl}/coach/practice/games/${encodeURIComponent(id)}/resign`,
      {},
    );
  }
}
