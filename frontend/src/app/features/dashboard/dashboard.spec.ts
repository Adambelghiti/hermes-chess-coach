import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { DashboardComponent } from './dashboard';
import { SessionStore } from '../../state/session.store';
import { RecentAnalysesStore } from '../../state/recent-analyses.store';
import { CoachApiService } from '../../api/coach-api.service';
import { CoachInsights } from '../../api/api.types';

const coachInsights: CoachInsights = {
  accounts: ['alice'],
  generatedAt: '2026-01-02T00:00:00Z',
  date: '2026-01-01',
  games: 1,
  flaggedMoves: 2,
  minRating: null,
  maxRating: null,
  daily: {
    date: '2026-01-01',
    games: 1,
    mistakes: 1,
    blunders: 1,
    brilliantMoves: 2,
    averageCentipawnLoss: 55,
    worstGame: {
      url: 'https://www.chess.com/game/live/1',
      account: 'alice',
      color: 'WHITE',
      opponent: 'bob',
      opponentRating: 1500,
      result: 'win',
      playedAt: '2026-01-01T10:00:00Z',
      moveCount: 30,
      blunders: 1,
      averageCentipawnLoss: 55,
    },
  },
  radar: [
    { key: 'TACTICS', label: 'Tactics', count: 2, value: 100 },
    { key: 'OPENING', label: 'Opening', count: 0, value: 0 },
  ],
  openings: [],
  moveNumbers: [],
  phases: [],
  pieces: [],
  squares: [],
  patterns: [],
  trend: [],
  baselineRadar: [],
  trendDays: 30,
  repertoire: [],
  sessions: null,
};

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
      providers: [
        provideRouter([]),
        { provide: CoachApiService, useValue: { getCoachInsights: () => of(coachInsights) } },
      ],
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

  it('shows the daily debrief, worst game and weakness radar', () => {
    fixture.detectChanges();

    const element = fixture.nativeElement as HTMLElement;
    const text = element.textContent ?? '';
    expect(text).toContain('Weakness radar');
    expect(text).toContain('Brilliants');
    expect(text).toContain('Worst game by CPL');
    expect(text).toContain('55 CPL');
    expect(element.querySelector('app-radar-chart')).toBeTruthy();
  });
});
