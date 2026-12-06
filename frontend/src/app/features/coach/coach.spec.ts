import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
} from '@angular/common/http/testing';

import { CoachComponent } from './coach';
import { authInterceptor } from '../../core/auth.interceptor';
import {
  CoachAccountsResponse,
  CoachBrilliant,
  CoachCompare,
  CoachInsights,
  CoachNarrative,
  CoachPuzzle,
  CoachPuzzleAttempt,
  CoachPuzzlesResponse,
  CoachRefreshStatus,
  CoachTrainingPlan,
  CoachTrendPoint,
  PracticeGame,
} from '../../api/api.types';

describe('Coach', () => {
  let component: CoachComponent;
  let fixture: ComponentFixture<CoachComponent>;
  let http: HttpTestingController;

  const accountsResponse: CoachAccountsResponse = {
    configured: true,
    accounts: [
      { username: 'alice', games: 2, flaggedMoves: 4 },
      { username: 'bob', games: 1, flaggedMoves: 1 },
    ],
    refresh: {
      state: 'IDLE',
      completed: 0,
      total: 0,
      message: null,
      startedAt: null,
      finishedAt: null,
      accounts: ['alice', 'bob'],
    },
  };

  const insightsResponse: CoachInsights = {
    accounts: ['alice', 'bob'],
    generatedAt: '2026-01-01T00:00:00Z',
    date: '2026-01-01',
    games: 3,
    flaggedMoves: 5,
    minRating: null,
    maxRating: null,
    daily: {
      date: '2026-01-01',
      games: 3,
      mistakes: 3,
      blunders: 2,
      brilliantMoves: 1,
      averageCentipawnLoss: 62.5,
      worstGame: {
        url: 'https://www.chess.com/game/live/3',
        account: 'alice',
        color: 'WHITE',
        opponent: 'carol',
        opponentRating: 1600,
        result: 'loss',
        playedAt: '2026-01-01T18:00:00Z',
        moveCount: 40,
        blunders: 2,
        averageCentipawnLoss: 80,
      },
    },
    radar: [
      { key: 'TACTICS', label: 'Tactics', count: 2, value: 40 },
      { key: 'OPENING', label: 'Opening', count: 1, value: 20 },
    ],
    openings: [
      {
        eco: 'C20',
        name: "King's Pawn Game",
        count: 3,
        games: 2,
        examples: ['Qh5 (move 2)'],
      },
    ],
    moveNumbers: [{ key: '1-10', label: '1-10 moves', count: 4 }],
    phases: [{ phase: 'OPENING', label: 'Opening', white: 2, black: 2 }],
    pieces: [{ key: 'QUEEN', label: 'Queen', count: 2 }],
    squares: [{ key: 'h5', label: 'h5', count: 2 }],
    patterns: [{ key: 'QUEEN_EARLY', label: 'Early queen move', count: 2 }],
    trend: trendPoints(30),
    baselineRadar: [
      { key: 'TACTICS', label: 'Tactics', count: 4, value: 55 },
      { key: 'OPENING', label: 'Opening', count: 3, value: 45 },
    ],
    trendDays: 30,
    repertoire: [
      {
        eco: 'C20',
        name: "King's Pawn Game",
        color: 'WHITE',
        games: 2,
        wins: 1,
        losses: 1,
        draws: 0,
        winRate: 50,
        averageCpl: 40,
        mistakes: 1,
        blunders: 1,
        mistakesPer100Moves: 2.5,
      },
    ],
    sessions: {
      timeClasses: [
        {
          timeClass: 'blitz',
          games: 3,
          wins: 1,
          losses: 2,
          draws: 0,
          winRate: 33.3,
          averageCpl: 62.5,
          mistakesPer100Moves: 4.2,
        },
      ],
      timeOfDay: [{ key: '18-23', label: '18:00–23:59', count: 3 }],
      sessions: 1,
      averageSessionMinutes: 45,
      longestLossStreak: 2,
      blunderRateAfterThreeLosses: null,
      overallBlunderRate: 4.2,
      insight: 'No clear tilt signal in this window.',
    },
  };

  function trendPoints(days: number): CoachTrendPoint[] {
    return Array.from({ length: days }, (_, index) => ({
      date: `2025-12-${String(index + 1).padStart(2, '0')}`,
      games: 1,
      moves: 40,
      mistakes: 2,
      blunders: 1,
      brilliantMoves: 0,
      averageCentipawnLoss: 40 + index,
      mistakesPer100Moves: 7.5,
    }));
  }

  const puzzle: CoachPuzzle = {
    id: 'puzzle-1',
    gameUrl: 'https://www.chess.com/game/live/1',
    account: 'alice',
    color: 'WHITE',
    opponent: 'bob',
    opponentRating: 1500,
    playedAt: '2026-01-01T10:00:00Z',
    moveNumber: 11,
    ply: 21,
    fen: 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1',
    playedSan: 'h4',
    playedUci: 'h2h4',
    classification: 'BLUNDER',
    centipawnLoss: 320,
    phase: 'MIDDLEGAME',
    patterns: ['HANGING_PIECE'],
    dueDate: null,
    attempts: 0,
    successes: 0,
    intervalDays: 0,
    due: true,
  };

  const puzzlesResponse: CoachPuzzlesResponse = {
    puzzles: [puzzle],
    due: 1,
    total: 1,
  };

  const puzzleAttempt: CoachPuzzleAttempt = {
    id: 'puzzle-1',
    correct: false,
    playedUci: 'h2h4',
    bestMove: 'e2e4',
    line: ['e2e4', 'e7e5', 'g1f3'],
    lineSan: ['e4', 'e5', 'Nf3'],
    centipawns: 25,
    mateIn: null,
    message: 'Not the best move. The engine preferred e2e4.',
    puzzle: { ...puzzle, attempts: 1, successes: 0 },
  };

  const narrativeResponse: CoachNarrative = {
    date: '2026-01-01',
    source: 'RULE_BASED',
    headline: 'Training focus: Tactics',
    narrative: 'You played 3 games and found one brilliant move.',
    drills: ['Solve ten puzzles on loose pieces (10 min).'],
    generatedAt: '2026-01-01T00:00:00Z',
    week: {
      from: '2025-12-26',
      to: '2026-01-01',
      games: 3,
      mistakes: 4,
      blunders: 2,
      brilliantMoves: 1,
      averageCentipawnLoss: 45,
      previousGames: 5,
      previousMistakes: 8,
      previousBlunders: 3,
      previousAverageCentipawnLoss: 60,
    },
  };

  const trainingResponse: CoachTrainingPlan = {
    date: '2026-01-01',
    drills: [
      {
        id: 'TACTICS',
        axis: 'TACTICS',
        label: 'Tactics',
        description: 'Solve ten puzzles on loose pieces and missed captures (10 min).',
        completedToday: false,
        completions: 0,
        streak: 0,
        currentShare: 67,
        nextDayShare: 50,
      },
      {
        id: 'GENERIC_1',
        axis: null,
        label: 'Game review',
        description: 'Review your highest-CPL game (10 min).',
        completedToday: false,
        completions: 0,
        streak: 0,
        currentShare: null,
        nextDayShare: null,
      },
    ],
    completedToday: 0,
    streak: 0,
    longestStreak: 2,
  };

  const brilliant: CoachBrilliant = {
    gameUrl: 'https://www.chess.com/game/live/9',
    account: 'alice',
    color: 'WHITE',
    opponent: 'bob',
    opponentRating: 1500,
    result: 'WIN',
    playedAt: '2026-01-01T10:00:00Z',
    timeClass: 'blitz',
    moveNumber: 26,
    ply: 51,
    san: 'Nxf7',
    uci: 'g5f7',
    beforeFen: 'r5k1/5pp1/4p1np/2qpP1NQ/2b5/P6R/5PPP/2R3K1 w - - 0 26',
    afterFen: 'r5k1/5Np1/4p1np/2qpP2Q/2b5/P6R/5PPP/2R3K1 b - - 0 26',
    bestMove: 'g5f7',
    centipawns: 200,
    mateIn: null,
    sacrificeValue: 200,
    reason: 'Knight sacrifice',
  };

  const compareResponse: CoachCompare = {
    from: '2026-01-01',
    to: '2026-01-02',
    fromInsights: insightsResponse,
    toInsights: { ...insightsResponse, date: '2026-01-02' },
  };

  const runningStatus: CoachRefreshStatus = {
    state: 'RUNNING',
    completed: 0,
    total: 2,
    message: 'Analysing games…',
    startedAt: '2026-01-01T00:00:00Z',
    finishedAt: null,
    accounts: ['alice', 'bob'],
  };

  const finishedStatus: CoachRefreshStatus = {
    ...runningStatus,
    state: 'SUCCEEDED',
    completed: 2,
    message: 'Imported 2 new games.',
    finishedAt: '2026-01-01T00:02:00Z',
  };

  const startedGame: PracticeGame = {
    id: 'game-1',
    fen: 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1',
    playerColor: 'WHITE',
    turn: 'WHITE',
    rating: 1200,
    status: 'ACTIVE',
    result: null,
    message: 'New game. You are White.',
    moves: [],
  };

  const playedGame: PracticeGame = {
    ...startedGame,
    fen: 'rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2',
    turn: 'WHITE',
    message: 'Good move.',
    moves: [
      {
        ply: 1,
        moveNumber: 1,
        color: 'WHITE',
        uci: 'e2e4',
        classification: 'GOOD',
        centipawnLoss: 30,
        bestMove: 'e2e4',
        comment: 'Good move.',
      },
      {
        ply: 2,
        moveNumber: 1,
        color: 'BLACK',
        uci: 'e7e5',
        classification: null,
        centipawnLoss: null,
        bestMove: null,
        comment: 'Engine reply.',
      },
    ],
  };

  async function createComponent() {
    await TestBed.configureTestingModule({
      imports: [CoachComponent],
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CoachComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function flushNarrative(narrative = narrativeResponse) {
    http
      .expectOne((request) => request.url === '/api/coach/narrative')
      .flush(narrative);
  }

  function flushTraining(plan = trainingResponse) {
    http
      .expectOne((request) => request.url === '/api/coach/training')
      .flush(plan);
  }

  function flushInitialLoad(accounts = accountsResponse) {
    http.expectOne('/api/coach/accounts').flush(accounts);
    if (accounts.configured) {
      http
        .expectOne((request) => request.url === '/api/coach/insights')
        .flush(insightsResponse);
      flushNarrative();
      flushTraining();
    }
  }

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('loads the accounts and then the insights', async () => {
    await createComponent();

    flushInitialLoad();

    expect(component.configured()).toBe(true);
    expect(component.configuredAccounts().length).toBe(2);
    expect(component.insights()?.games).toBe(3);
    expect(component.loading()).toBe(false);
  });

  it('does not request insights when no accounts are configured', async () => {
    await createComponent();

    flushInitialLoad({
      ...accountsResponse,
      configured: false,
      accounts: [],
    });

    expect(component.insights()).toBeNull();
  });

  it('polls a refresh until it finishes, then reloads the insights', async () => {
    vi.useFakeTimers();
    await createComponent();
    flushInitialLoad();

    component.refresh();
    http
      .expectOne({ method: 'POST', url: '/api/coach/refresh' })
      .flush(runningStatus);
    expect(component.refreshing()).toBe(true);

    vi.advanceTimersByTime(2500);
    http.expectOne('/api/coach/refresh').flush(finishedStatus);

    // A completed refresh reloads the accounts, which in turn reloads insights.
    http
      .expectOne('/api/coach/accounts')
      .flush({ ...accountsResponse, refresh: finishedStatus });
    http
      .expectOne((request) => request.url === '/api/coach/insights')
      .flush(insightsResponse);
    flushNarrative();
    flushTraining();

    expect(component.refreshing()).toBe(false);
    expect(component.refreshStatus()?.completed).toBe(2);
  });

  it('rejects an inverted rating range without calling the server', async () => {
    await createComponent();
    flushInitialLoad();

    component.minRating.set(1800);
    component.maxRating.set(1200);
    component.applyRatingFilter();

    expect(component.error()).toContain('Minimum rating');
  });

  it('shows the daily report, weakness radar and rule-based narrative', async () => {
    await createComponent();
    flushInitialLoad();
    fixture.detectChanges();

    expect(component.insights()?.daily?.brilliantMoves).toBe(1);
    expect(component.insights()?.daily?.averageCentipawnLoss).toBe(62.5);
    expect(component.focus()?.key).toBe('TACTICS');
    expect(component.narrative()?.source).toBe('RULE_BASED');

    const element = fixture.nativeElement as HTMLElement;
    const text = element.textContent ?? '';
    expect(text).toContain('Weakness radar');
    expect(text).toContain('Conversational coach');
    expect(text).toContain('Brilliant moves');
    expect(text).toContain('Worst game by average CPL');
    expect(element.querySelector('app-radar-chart')).toBeTruthy();
  });

  it('shows trend charts and a baseline radar, and reloads when the window changes', async () => {
    await createComponent();
    flushInitialLoad();
    fixture.detectChanges();

    expect(component.trend().length).toBe(30);
    expect(component.baselineRadar().length).toBe(2);
    expect(component.baselineLabel()).toContain('30');

    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelectorAll('app-trend-chart').length).toBe(2);
    expect(element.textContent).toContain('Mistake trend');

    component.setTrendDays(7);
    http
      .expectOne(
        (request) =>
          request.url === '/api/coach/insights' &&
          request.params.get('trendDays') === '7',
      )
      .flush({ ...insightsResponse, trend: trendPoints(7), trendDays: 7 });
    flushNarrative();
    flushTraining();

    expect(component.trendDays()).toBe(7);
    expect(component.trend().length).toBe(7);
    expect(component.baselineLabel()).toContain('7');
  });

  it('shows the opening repertoire and session tilt report', async () => {
    await createComponent();
    flushInitialLoad();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Opening repertoire');
    expect(text).toContain("King's Pawn Game");
    expect(text).toContain('Sessions & tilt');
    expect(component.insights()?.repertoire.length).toBe(1);
  });

  it('loads the brilliant gallery when its tab opens', async () => {
    await createComponent();
    flushInitialLoad();

    component.setTab('gallery');
    http
      .expectOne((request) => request.url === '/api/coach/brilliants')
      .flush([brilliant]);

    expect(component.brilliants().length).toBe(1);
    expect(component.brilliantsLoading()).toBe(false);

    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Brilliant gallery');
    expect(text).toContain('Nxf7');
  });

  it('compares the selected day with a second day', async () => {
    await createComponent();
    flushInitialLoad();

    component.setTab('compare');
    const request = http.expectOne(
      (candidate) =>
        candidate.url === '/api/coach/compare' &&
        candidate.params.get('from') === '2026-01-01' &&
        candidate.params.get('to') === '2026-01-01',
    );
    request.flush(compareResponse);

    expect(component.compare()?.from).toBe('2026-01-01');
    expect(component.compare()?.to).toBe('2026-01-02');

    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Compare two days');
  });

  it('shows the weekly comparison and answers a constrained follow-up', async () => {
    await createComponent();
    flushInitialLoad();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Last 7 days');
    expect(text).toContain('Previous week');

    component.followUpQuestion.set('How are my tactics?');
    component.askCoach();
    const request = http.expectOne(
      (candidate) => candidate.url === '/api/coach/narrative/follow-up',
    );
    expect(request.request.body.question).toBe('How are my tactics?');
    request.flush({
      question: 'How are my tactics?',
      answer: 'Tactics account for 50% of your flagged moves.',
      source: 'RULE_BASED',
      topics: ['tactics', 'training plan'],
    });

    expect(component.followUp()?.answer).toContain('Tactics account for 50%');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Tactics account for 50%',
    );
  });

  it('shows the training plan and marks a drill complete', async () => {
    await createComponent();
    flushInitialLoad();

    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Training plan');
    expect(text).toContain('Tactics');
    expect(text).toContain('best 2');

    component.completeDrill('TACTICS');
    const request = http.expectOne(
      (candidate) => candidate.url === '/api/coach/training/complete',
    );
    expect(request.request.body.drillId).toBe('TACTICS');
    request.flush({
      ...trainingResponse,
      completedToday: 1,
      streak: 1,
      drills: [
        { ...trainingResponse.drills[0], completedToday: true, completions: 1, streak: 1 },
        trainingResponse.drills[1],
      ],
    });

    expect(component.trainingPlan()?.completedToday).toBe(1);
    expect(component.trainingBusy()).toBe(false);
  });

  it('loads due puzzles and submits an attempt from the board', async () => {
    await createComponent();
    flushInitialLoad();

    component.setTab('puzzles');
    http
      .expectOne(
        (request) =>
          request.url === '/api/coach/puzzles' &&
          request.params.get('dueOnly') === 'true',
      )
      .flush(puzzlesResponse);

    expect(component.puzzles()?.due).toBe(1);

    component.selectPuzzle(puzzle);
    expect(component.activePuzzle()?.id).toBe('puzzle-1');
    expect(component.puzzleAttempt()).toBeNull();

    component.onPuzzleSquareClick('h2');
    expect(component.puzzleSelected()).toBe('h2');
    expect(component.puzzleTargets()).toContain('h4');

    component.onPuzzleSquareClick('h4');
    const request = http.expectOne({
      method: 'POST',
      url: '/api/coach/puzzles/puzzle-1/attempt',
    });
    expect(request.request.body).toEqual({ uci: 'h2h4' });
    request.flush(puzzleAttempt);

    expect(component.puzzleAttempt()?.correct).toBe(false);
    expect(component.puzzleAttempt()?.lineSan).toEqual(['e4', 'e5', 'Nf3']);
    expect(component.activePuzzle()?.attempts).toBe(1);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Not the best move',
    );

    component.nextPuzzle();
    http
      .expectOne(
        (request) =>
          request.url === '/api/coach/puzzles' &&
          request.params.get('dueOnly') === 'true',
      )
      .flush({ puzzles: [], due: 0, total: 1 });

    expect(component.activePuzzle()).toBeNull();
    expect(component.puzzleAttempt()).toBeNull();
  });

  it('requests the selected day and keeps the date in sync', async () => {
    await createComponent();
    flushInitialLoad();

    component.onDateChange('2025-12-31');

    http
      .expectOne(
        (request) =>
          request.url === '/api/coach/insights' &&
          request.params.get('date') === '2025-12-31',
      )
      .flush({ ...insightsResponse, date: '2025-12-31' });
    flushNarrative({ ...narrativeResponse, date: '2025-12-31' });
    flushTraining({ ...trainingResponse, date: '2025-12-31' });

    expect(component.selectedDate()).toBe('2025-12-31');
    expect(component.insights()?.date).toBe('2025-12-31');
  });

  it('starts a practice game and plays a move by clicking squares', async () => {
    await createComponent();
    flushInitialLoad();
    component.setTab('practice');

    component.startPractice();
    http
      .expectOne({ method: 'POST', url: '/api/coach/practice/games' })
      .flush(startedGame);
    expect(component.practice()?.id).toBe('game-1');

    component.onSquareClick('e2');
    expect(component.selectedSquare()).toBe('e2');
    expect(component.legalTargets()).toContain('e4');

    component.onSquareClick('e4');
    http
      .expectOne({
        method: 'POST',
        url: '/api/coach/practice/games/game-1/moves',
      })
      .flush(playedGame);

    expect(component.selectedSquare()).toBeNull();
    expect(component.practice()?.moves.length).toBe(2);
    expect(component.feedbackMove()?.classification).toBe('GOOD');
    expect(component.practiceMoveRows().map((row) => row.san)).toEqual(['e4', 'e5']);
  });

  it('resigns the practice game and stops accepting moves', async () => {
    await createComponent();
    flushInitialLoad();

    component.startPractice();
    http
      .expectOne({ method: 'POST', url: '/api/coach/practice/games' })
      .flush(startedGame);

    component.resignPractice();
    http
      .expectOne({
        method: 'POST',
        url: '/api/coach/practice/games/game-1/resign',
      })
      .flush({
        ...startedGame,
        status: 'RESIGNED',
        result: 'BLACK_WINS',
        message: 'You resigned.',
      });

    expect(component.practice()?.status).toBe('RESIGNED');
    expect(component.practiceStatus()).toBe('You resigned');
    expect(component.practiceInteractive()).toBe(false);
  });

  it('shows the server message when a practice move is rejected', async () => {
    await createComponent();
    flushInitialLoad();

    component.startPractice();
    http
      .expectOne({ method: 'POST', url: '/api/coach/practice/games' })
      .flush(startedGame);

    component.onSquareClick('e2');
    component.onSquareClick('e4');
    http
      .expectOne({
        method: 'POST',
        url: '/api/coach/practice/games/game-1/moves',
      })
      .flush(
        { status: 400, code: 'INVALID_REQUEST', message: 'Illegal move' },
        { status: 400, statusText: 'Bad Request' },
      );

    expect(component.practiceError()).toBeTruthy();
    expect(component.practiceBusy()).toBe(false);
  });
});
