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

  const accepted = { id: 'job-1', state: 'QUEUED' as const };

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

  function submit(id = 'job-1') {
    store.startAnalysis('1. e4 *', 12).subscribe();
    http.expectOne('/api/reviews/jobs').flush({ id, state: 'QUEUED' });
  }

  it('shows the server message when a job fails, not an object', async () => {
    submit();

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
    store.startAnalysis('not a pgn', 12).subscribe({ error: () => {} });
    http.expectOne('/api/reviews/jobs').flush(
      {
        status: 400,
        code: 'INVALID_PGN',
        message: 'PGN is malformed or contains illegal moves',
      },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(store.status()).toBe('failed');
    expect(store.errorMsg()).toBe('PGN is malformed or contains illegal moves');
  });

  it('loads the result when the job succeeds', async () => {
    submit('job-2');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-2')
      .flush({ id: 'job-2', state: 'SUCCEEDED' });

    http.expectOne('/api/reviews/jobs/job-2/result').flush({
      moveCount: 1,
      positions: ['start'],
      moves: [],
      statistics: {},
    });

    expect(store.status()).toBe('completed');
    expect(store.result()?.moveCount).toBe(1);
    expect(store.errorMsg()).toBeNull();
  });

  it('keeps polling while the job is queued or running', async () => {
    submit('job-3');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-3')
      .flush({ id: 'job-3', state: 'RUNNING' });
    expect(store.status()).toBe('running');

    await vi.advanceTimersByTimeAsync(1500);
    http.expectOne('/api/reviews/jobs/job-3').flush({
      id: 'job-3',
      state: 'FAILED',
      error: { status: 503, code: 'ENGINE_UNAVAILABLE', message: 'down' },
    });
  });

  it('resumes a job that is already being polled without duplicating requests', async () => {
    submit('job-4');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-4')
      .flush({ id: 'job-4', state: 'RUNNING' });

    store.resumeAnalysis('job-4');

    await vi.advanceTimersByTimeAsync(1500);
    // expectOne fails if resume started a second polling stream.
    http.expectOne('/api/reviews/jobs/job-4').flush({
      id: 'job-4',
      state: 'FAILED',
      error: { status: 503, code: 'ENGINE_UNAVAILABLE', message: 'down' },
    });
  });

  it('resumes an unknown job id, e.g. after a page refresh', async () => {
    store.resumeAnalysis('job-5');

    expect(store.jobId()).toBe('job-5');
    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-5')
      .flush({ id: 'job-5', state: 'RUNNING' });

    expect(store.status()).toBe('running');
  });

  it('reports a missing job after a refresh', async () => {
    store.resumeAnalysis('gone');

    await vi.advanceTimersByTimeAsync(1);
    http.expectOne('/api/reviews/jobs/gone').flush(
      {
        status: 404,
        code: 'JOB_NOT_FOUND',
        message: 'Review job was not found',
      },
      { status: 404, statusText: 'Not Found' },
    );

    expect(store.status()).toBe('failed');
    expect(store.errorMsg()).toBe('Review job was not found');
  });

  it('cancels an active job and stops polling', async () => {
    submit('job-6');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-6')
      .flush({ id: 'job-6', state: 'RUNNING' });

    store.cancelAnalysis();

    http
      .expectOne({ method: 'DELETE', url: '/api/reviews/jobs/job-6' })
      .flush({ id: 'job-6', state: 'CANCELLED' });

    expect(store.status()).toBe('cancelled');
    expect(store.errorMsg()).toBe('The analysis was cancelled.');

    await vi.advanceTimersByTimeAsync(5000);
    // No further status requests are allowed; http.verify() would catch one.
  });

  it('keeps the result when cancellation loses the race to completion', async () => {
    submit('job-race');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-race')
      .flush({ id: 'job-race', state: 'RUNNING' });

    store.cancelAnalysis();

    // The backend returns the terminal state it actually reached. Losing the
    // race to completion must keep the result instead of discarding it.
    http
      .expectOne({ method: 'DELETE', url: '/api/reviews/jobs/job-race' })
      .flush({ id: 'job-race', state: 'SUCCEEDED' });

    http.expectOne('/api/reviews/jobs/job-race/result').flush({
      moveCount: 2,
      positions: ['a', 'b'],
      moves: [],
      statistics: {},
    });

    expect(store.status()).toBe('completed');
    expect(store.result()?.moveCount).toBe(2);
    expect(store.errorMsg()).toBeNull();
  });

  it('cancels a job while its submission is still in flight', async () => {
    store.startAnalysis('1. e4 *', 12).subscribe();

    // No job id exists yet, but the user can still press Cancel.
    store.cancelAnalysis();

    http
      .expectOne('/api/reviews/jobs')
      .flush({ id: 'job-early', state: 'QUEUED' });

    http
      .expectOne({ method: 'DELETE', url: '/api/reviews/jobs/job-early' })
      .flush({ id: 'job-early', state: 'CANCELLED' });

    expect(store.status()).toBe('cancelled');
    expect(store.errorMsg()).toBe('The analysis was cancelled.');
  });

  it('ignores a result that arrives after a newer analysis starts', async () => {
    submit('old-job');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/old-job')
      .flush({ id: 'old-job', state: 'SUCCEEDED' });

    const staleResult = http.expectOne('/api/reviews/jobs/old-job/result');

    store.startAnalysis('1. d4 *', 10).subscribe();
    http
      .expectOne('/api/reviews/jobs')
      .flush({ id: 'new-job', state: 'QUEUED' });

    staleResult.flush({
      moveCount: 99,
      positions: [],
      moves: [],
      statistics: {},
    });

    expect(store.jobId()).toBe('new-job');
    expect(store.result()).toBeNull();

    await vi.advanceTimersByTimeAsync(1);
    http.expectOne('/api/reviews/jobs/new-job').flush({
      id: 'new-job',
      state: 'FAILED',
      error: { status: 503, code: 'ENGINE_UNAVAILABLE', message: 'down' },
    });
  });

  it('does not delete a completed job', async () => {
    submit('job-7');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/job-7')
      .flush({ id: 'job-7', state: 'SUCCEEDED' });
    http.expectOne('/api/reviews/jobs/job-7/result').flush({
      moveCount: 3,
      positions: ['a', 'b'],
      moves: [],
      statistics: {},
    });

    store.cancelAnalysis();

    http.expectNone('/api/reviews/jobs/job-7');
    expect(store.status()).toBe('completed');
    expect(store.result()?.moveCount).toBe(3);
  });

  it('stops the previous polling stream when a new analysis starts', async () => {
    submit('old-job');

    await vi.advanceTimersByTimeAsync(1);
    http
      .expectOne('/api/reviews/jobs/old-job')
      .flush({ id: 'old-job', state: 'RUNNING' });

    store.startAnalysis('1. d4 *', 10).subscribe();
    http.expectOne('/api/reviews/jobs').flush({ id: 'new-job', state: 'QUEUED' });

    await vi.advanceTimersByTimeAsync(1500);
    // expectOne fails if the old stream is still polling.
    http.expectOne('/api/reviews/jobs/new-job').flush({
      id: 'new-job',
      state: 'FAILED',
      error: { status: 503, code: 'ENGINE_UNAVAILABLE', message: 'down' },
    });
  });

  it('clears the previous job when a new analysis is submitted', () => {
    store.startAnalysis('1. e4 *', 12).subscribe();
    http.expectOne('/api/reviews/jobs').flush(accepted);

    expect(store.jobId()).toBe('job-1');

    store.startAnalysis('1. d4 *', 12).subscribe();
    http.expectOne('/api/reviews/jobs').flush({ id: 'job-2', state: 'QUEUED' });

    expect(store.jobId()).toBe('job-2');
    expect(store.result()).toBeNull();
  });

  it('retries a transient polling error instead of failing the review', async () => {
    submit('job-retry');

    await vi.advanceTimersByTimeAsync(1);
    http.expectOne('/api/reviews/jobs/job-retry').flush(
      { status: 503, code: 'UPSTREAM_UNAVAILABLE', message: 'temporarily down' },
      { status: 503, statusText: 'Service Unavailable' },
    );

    expect(store.retrying()).toBe(true);
    expect(store.status()).not.toBe('failed');

    // First backoff is 2 seconds; the timer ticks at 1.5s and 3s.
    await vi.advanceTimersByTimeAsync(3000);
    http
      .expectOne('/api/reviews/jobs/job-retry')
      .flush({ id: 'job-retry', state: 'RUNNING' });

    expect(store.retrying()).toBe(false);
    expect(store.status()).toBe('running');

    // Finish the stream so the polling subscription does not leak between tests.
    await vi.advanceTimersByTimeAsync(1500);
    http.expectOne('/api/reviews/jobs/job-retry').flush({
      id: 'job-retry',
      state: 'FAILED',
      error: { status: 503, code: 'ENGINE_UNAVAILABLE', message: 'down' },
    });
  });

  it('honours Retry-After before polling again', async () => {
    submit('job-429');

    await vi.advanceTimersByTimeAsync(1);
    http.expectOne('/api/reviews/jobs/job-429').flush(
      { status: 429, code: 'RATE_LIMITED', message: 'slow down' },
      {
        status: 429,
        statusText: 'Too Many Requests',
        headers: { 'Retry-After': '5' },
      },
    );

    expect(store.retrying()).toBe(true);

    // The 5-second block skips the 1.5s, 3s and 4.5s ticks; 6s issues a request.
    await vi.advanceTimersByTimeAsync(6000);
    http
      .expectOne('/api/reviews/jobs/job-429')
      .flush({ id: 'job-429', state: 'RUNNING' });

    expect(store.retrying()).toBe(false);

    await vi.advanceTimersByTimeAsync(1500);
    http.expectOne('/api/reviews/jobs/job-429').flush({
      id: 'job-429',
      state: 'FAILED',
      error: { status: 503, code: 'ENGINE_UNAVAILABLE', message: 'down' },
    });
  });
});
