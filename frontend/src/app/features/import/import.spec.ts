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

  const playerGame = {
    url: 'https://www.chess.com/game/1',
    pgn: '1. e4 e5 *',
    time_class: 'blitz',
    white: { username: 'magnuscarlsen', rating: 2830, result: 'win' },
    black: { username: 'opponent', rating: 2790, result: 'resigned' },
  };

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

  it('reports the server message when a submission is rejected', () => {
    component.pgnInput.set('1. e4 e5 *');

    component.validatePgn();

    http.expectOne('/api/reviews/jobs').flush(
      { status: 400, code: 'INVALID_PGN', message: 'PGN is malformed' },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(component.pgnStatus()?.type).toBe('error');
    expect(component.pgnStatus()?.message).toContain('PGN is malformed');
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('searches a player, loads the newest archive, and lists games', () => {
    component.activeTab.set('player');
    component.playerSearch.set('MagnusCarlsen');

    component.searchPlayer();

    http
      .expectOne('/api/players/MagnusCarlsen')
      .flush({ username: 'magnuscarlsen', title: 'GM', url: 'https://chess.com/member/magnuscarlsen' });

    http.expectOne('/api/players/MagnusCarlsen/archives').flush({
      archives: [
        'https://api.chess.com/pub/player/magnuscarlsen/games/2024/01',
        'https://api.chess.com/pub/player/magnuscarlsen/games/2024/05',
      ],
    });

    expect(component.player()?.username).toBe('magnuscarlsen');
    expect(component.archives().map((archive) => archive.label)).toEqual([
      'May 2024',
      'January 2024',
    ]);
    expect(component.selectedArchive()?.label).toBe('May 2024');

    http
      .expectOne('/api/players/magnuscarlsen/games/2024/5')
      .flush({ games: [playerGame] });

    expect(component.games().length).toBe(1);
    expect(component.gamesLoading()).toBe(false);
  });

  it('rejects an invalid username before calling the backend', () => {
    component.playerSearch.set('bad name!');

    component.searchPlayer();

    expect(component.playerStatus()?.type).toBe('error');
    http.expectNone('/api/players/bad name!');
  });

  it('shows the server message when a player is missing', () => {
    component.playerSearch.set('nobody');

    component.searchPlayer();

    http.expectOne('/api/players/nobody').flush(
      { status: 404, code: 'PLAYER_NOT_FOUND', message: 'Player not found' },
      { status: 404, statusText: 'Not Found' },
    );

    expect(component.playerStatus()?.type).toBe('error');
    expect(component.playerStatus()?.message).toContain('Player not found');
  });

  it('explains rate limiting with the retry delay', () => {
    component.playerSearch.set('magnus');

    component.searchPlayer();

    http.expectOne('/api/players/magnus').flush(
      { status: 429, code: 'RATE_LIMITED', message: 'Too many requests' },
      {
        status: 429,
        statusText: 'Too Many Requests',
        headers: { 'Retry-After': '7' },
      },
    );

    expect(component.playerStatus()?.message).toContain('7 seconds');
  });

  it('ignores a stale player response after a newer search starts', () => {
    component.playerSearch.set('first');
    component.searchPlayer();
    const firstProfile = http.expectOne('/api/players/first');

    component.playerSearch.set('second');
    component.searchPlayer();
    const secondProfile = http.expectOne('/api/players/second');

    secondProfile.flush({ username: 'second', title: null, url: null });
    http.expectOne('/api/players/second/archives').flush({
      archives: ['https://api.chess.com/pub/player/second/games/2024/05'],
    });
    http.expectOne('/api/players/second/games/2024/5').flush({ games: [playerGame] });

    // The first lookup resolves after the second one; it must not take over.
    firstProfile.flush({ username: 'first', title: null, url: null });

    expect(component.player()?.username).toBe('second');
    expect(component.selectedArchive()?.label).toBe('May 2024');
    http.expectNone('/api/players/first/archives');
  });

  it('ignores stale games when the selected archive changes quickly', () => {
    component.playerSearch.set('magnus');
    component.searchPlayer();
    http.expectOne('/api/players/magnus').flush({ username: 'magnus' });
    http.expectOne('/api/players/magnus/archives').flush({
      archives: [
        'https://api.chess.com/pub/player/magnus/games/2024/01',
        'https://api.chess.com/pub/player/magnus/games/2024/05',
      ],
    });

    // The newest archive is auto-selected and its games request is in flight.
    const mayGames = http.expectOne('/api/players/magnus/games/2024/5');

    component.onArchiveChange(
      'https://api.chess.com/pub/player/magnus/games/2024/01',
    );
    const januaryGames = http.expectOne('/api/players/magnus/games/2024/1');

    januaryGames.flush({ games: [{ ...playerGame, url: 'january' }] });
    mayGames.flush({ games: [{ ...playerGame, url: 'may' }] });

    expect(component.selectedArchive()?.label).toBe('January 2024');
    expect(component.games().map((game) => game.url)).toEqual(['january']);
    expect(component.gamesLoading()).toBe(false);
  });

  it('clears loading flags when a new search invalidates in-flight requests', () => {
    component.playerSearch.set('magnus');
    component.searchPlayer();
    http.expectOne('/api/players/magnus').flush({ username: 'magnus' });
    http.expectOne('/api/players/magnus/archives').flush({
      archives: ['https://api.chess.com/pub/player/magnus/games/2024/05'],
    });

    // The games request is in flight, so the spinner is showing.
    const staleGames = http.expectOne('/api/players/magnus/games/2024/5');
    expect(component.gamesLoading()).toBe(true);

    component.playerSearch.set('bad name!');
    component.searchPlayer();

    expect(component.playerLoading()).toBe(false);
    expect(component.gamesLoading()).toBe(false);

    // The superseded response must not turn the spinner back on.
    staleGames.flush({ games: [playerGame] });
    expect(component.gamesLoading()).toBe(false);
  });

  it('starts an analysis for a selected Chess.com game', () => {
    vi.useFakeTimers();

    component.analyzeGame(playerGame);

    http.expectOne('/api/reviews/jobs').flush({ id: 'job-player', state: 'QUEUED' });

    expect(router.navigate).toHaveBeenCalledWith(['/review', 'job-player']);
  });
});
