import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { DashboardComponent } from './dashboard';
import { SessionStore } from '../../state/session.store';
import { RecentAnalysesStore } from '../../state/recent-analyses.store';

describe('Dashboard', () => {
  let component: DashboardComponent;
  let fixture: ComponentFixture<DashboardComponent>;
  let session: SessionStore;
  let recent: RecentAnalysesStore;

  beforeEach(async () => {
    sessionStorage.clear();
    localStorage.clear();

    await TestBed.configureTestingModule({
      imports: [DashboardComponent],
      providers: [provideRouter([])],
    }).compileComponents();

    session = TestBed.inject(SessionStore);
    recent = TestBed.inject(RecentAnalysesStore);
    fixture = TestBed.createComponent(DashboardComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  afterEach(() => {
    sessionStorage.clear();
    localStorage.clear();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('reports a ready engine', () => {
    session.setEngineConfigured(true);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Stockfish is configured and ready');
  });

  it('explains how to configure a missing engine', () => {
    session.setEngineConfigured(false);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Stockfish is not configured');
    expect(text).toContain('STOCKFISH_PATH');
  });

  it('shows the empty state when there are no recent analyses', () => {
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('No analyses yet');
  });

  it('lists recent analyses with a link to the review', () => {
    recent.add({ id: 'job-42', pgn: '1. e4 e5 *' });
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('1. e4 e5');

    const link = (fixture.nativeElement as HTMLElement).querySelector(
      'a[href="/review/job-42"]',
    );
    expect(link).toBeTruthy();
  });
});
