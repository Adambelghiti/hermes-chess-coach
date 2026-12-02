import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { ConnectComponent } from './connect';
import { authInterceptor } from '../../core/auth.interceptor';
import { SessionStore } from '../../state/session.store';

describe('Connect', () => {
  let component: ConnectComponent;
  let fixture: ComponentFixture<ConnectComponent>;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    sessionStorage.clear();

    await TestBed.configureTestingModule({
      imports: [ConnectComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);

    fixture = TestBed.createComponent(ConnectComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('sends the entered token on the authenticated status probe', () => {
    component.tokenInput.set('  my-token  ');

    component.onConnect();

    const request = http.expectOne('/api/coach/status');
    expect(request.request.headers.get('Authorization')).toBe(
      'Bearer my-token',
    );
    request.flush({ application: 'Hermes Chess Coach', status: 'READY' });
  });

  it('keeps the token and navigates when the probe succeeds', () => {
    component.tokenInput.set('good-token');

    component.onConnect();

    http
      .expectOne('/api/coach/status')
      .flush({ application: 'Hermes Chess Coach', status: 'READY' });

    expect(TestBed.inject(SessionStore).token()).toBe('good-token');
    expect(component.errorMsg()).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/']);
  });

  it('drops a rejected token and reports the failure', () => {
    component.tokenInput.set('bad-token');

    component.onConnect();

    http
      .expectOne('/api/coach/status')
      .flush(
        { status: 401, code: 'UNAUTHORIZED' },
        { status: 401, statusText: 'Unauthorized' },
      );

    expect(TestBed.inject(SessionStore).token()).toBeNull();
    expect(component.isLoading()).toBe(false);
    expect(component.errorMsg()).toBe(
      'Failed connection. Verify the token or the server.',
    );
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('restores the previous token when a new token is rejected', () => {
    const session = TestBed.inject(SessionStore);
    session.setToken('previous-token');
    component.tokenInput.set('bad-token');

    component.onConnect();

    http
      .expectOne('/api/coach/status')
      .flush(null, { status: 401, statusText: 'Unauthorized' });

    expect(session.token()).toBe('previous-token');
  });

  it('remembers when the backend reports no configured engine', () => {
    component.tokenInput.set('good-token');

    component.onConnect();

    http.expectOne('/api/coach/status').flush({
      application: 'Hermes Chess Coach',
      status: 'READY',
      engine: 'NOT_CONFIGURED',
      version: '0.1.0',
    });

    expect(TestBed.inject(SessionStore).engineConfigured()).toBe(false);
  });

  it('explains why the session ended when redirected after a 401', () => {
    TestBed.inject(SessionStore).markExpired();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text.toLowerCase()).toContain('session expired');
  });
});
