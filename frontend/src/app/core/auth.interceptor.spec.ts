import { TestBed } from '@angular/core/testing';
import {
  HttpClient,
  HttpContext,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { SKIP_AUTH_REDIRECT, authInterceptor } from './auth.interceptor';
import { SessionStore } from '../state/session.store';

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let session: SessionStore;
  let router: Router;

  beforeEach(() => {
    sessionStorage.clear();

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });

    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    session = TestBed.inject(SessionStore);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
  });

  afterEach(() => {
    backend.verify();
    sessionStorage.clear();
  });

  it('attaches the bearer token when one is stored', () => {
    session.setToken('secret');

    http.get('/api/coach/status').subscribe();

    const request = backend.expectOne('/api/coach/status');
    expect(request.request.headers.get('Authorization')).toBe('Bearer secret');
    request.flush({});
  });

  it('clears the session and returns to connect on 401', () => {
    session.setToken('expired');

    http.get('/api/reviews/jobs/1').subscribe({ error: () => {} });
    backend
      .expectOne('/api/reviews/jobs/1')
      .flush({ status: 401 }, { status: 401, statusText: 'Unauthorized' });

    expect(session.token()).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/connect'], {
      queryParams: { reason: 'expired' },
    });
  });

  it('leaves the connect probe to the connect screen', () => {
    session.setToken('candidate');

    http
      .get('/api/coach/status', {
        context: new HttpContext().set(SKIP_AUTH_REDIRECT, true),
      })
      .subscribe({ error: () => {} });
    backend
      .expectOne('/api/coach/status')
      .flush({ status: 401 }, { status: 401, statusText: 'Unauthorized' });

    expect(session.token()).toBe('candidate');
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('keeps the session on non-authentication failures', () => {
    session.setToken('valid');

    http.get('/api/reviews/jobs/1').subscribe({ error: () => {} });
    backend
      .expectOne('/api/reviews/jobs/1')
      .flush({ status: 500 }, { status: 500, statusText: 'Server Error' });

    expect(session.token()).toBe('valid');
    expect(router.navigate).not.toHaveBeenCalled();
  });
});
