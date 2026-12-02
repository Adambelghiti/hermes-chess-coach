import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { ImportComponent } from './import';
import { authInterceptor } from '../../core/auth.interceptor';

describe('Import', () => {
  let component: ImportComponent;
  let fixture: ComponentFixture<ImportComponent>;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    sessionStorage.clear();

    await TestBed.configureTestingModule({
      imports: [ImportComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);

    fixture = TestBed.createComponent(ImportComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
    vi.useRealTimers();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('navigates to the job id returned by the server', () => {
    // Keep the polling timer from firing a status request during this test.
    vi.useFakeTimers();
    component.pgnInput.set('1. e4 e5 *');

    component.validatePgn();

    http.expectOne('/api/reviews/jobs').flush({ id: 'job-9', state: 'QUEUED' });

    expect(router.navigate).toHaveBeenCalledWith(['/review', 'job-9']);
  });

  it('reports a submission rejected by the server', () => {
    component.pgnInput.set('1. e4 e5 *');

    component.validatePgn();

    http.expectOne('/api/reviews/jobs').flush(
      { status: 400, code: 'INVALID_PGN', message: 'PGN is malformed' },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(component.pgnStatus()?.type).toBe('error');
    expect(component.pgnStatus()?.message).toContain('rejected');
    expect(router.navigate).not.toHaveBeenCalled();
  });
});
