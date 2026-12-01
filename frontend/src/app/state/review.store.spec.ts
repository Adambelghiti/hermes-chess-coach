import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { ReviewStore } from './review.store';
import { authInterceptor } from '../core/auth.interceptor';

describe('ReviewStore', () => {
  let store: ReviewStore;
  let http: HttpTestingController;

  beforeEach(() => {
    sessionStorage.clear();
    vi.useFakeTimers();

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });

    store = TestBed.inject(ReviewStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
    sessionStorage.clear();
  });

  it('shows the server message when a job fails, not an object', async () => {
    store.startAnalysis('1. e4 *', 12);
    http.expectOne('/api/reviews/jobs').flush({ id: 'job-1', state: 'QUEUED' });

    await vi.advanceTimersByTimeAsync(1);
    http.expectOne('/api/reviews/jobs/job-1').flush({
      id: 'job-1',
      state: 'FAILED',
      error: {
        status: 503,
        code: 'ENGINE_UNAVAILABLE',
        message: 'Chess engine is unavailable',
      },
    });

    expect(store.status()).toBe('failed');
    expect(typeof store.errorMsg()).toBe('string');
    expect(store.errorMsg()).not.toContain('[object Object]');
    expect(store.errorMsg()).toContain('Chess engine is unavailable');
    expect(store.errorMsg()).toContain('STOCKFISH_PATH');
  });

  it('shows the server message when submission is rejected', () => {
    store.startAnalysis('not a pgn', 12);
    http.expectOne('/api/reviews/jobs').flush(
      {
        status: 400,
        code: 'INVALID_PGN',
        message: 'PGN is malformed or contains illegal moves',
      },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(store.status()).toBe('failed');
    expect(store.errorMsg()).toBe(
      'PGN is malformed or contains illegal moves',
    );
  });

  it('loads the result when the job succeeds', async () => {
    store.startAnalysis('1. e4 *', 12);
    http.expectOne('/api/reviews/jobs').flush({ id: 'job-2', state: 'QUEUED' });

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-2')
      .flush({ id: 'job-2', state: 'SUCCEEDED' });

    http.expectOne('/api/reviews/jobs/job-2/result').flush({
      moveCount: 1,
      positions: ['start'],
      moves: [{ uci: 'e2e4' }],
      statistics: {},
    });

    expect(store.status()).toBe('completed');
    expect(store.result()?.moveCount).toBe(1);
    expect(store.errorMsg()).toBeNull();
  });

  it('keeps polling while the job is queued or running', async () => {
    store.startAnalysis('1. e4 *', 12);
    http.expectOne('/api/reviews/jobs').flush({ id: 'job-3', state: 'QUEUED' });

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-3')
      .flush({ id: 'job-3', state: 'RUNNING' });
    expect(store.status()).toBe('running');

    await vi.advanceTimersByTimeAsync(1500);
    http
      .expectOne('/api/reviews/jobs/job-3')
      .flush({ id: 'job-3', state: 'RUNNING' });
    expect(store.status()).toBe('running');
  });
});
