import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { RouterLink, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';

import { ReviewComponent } from './review';
import { ReviewStore } from '../../state/review.store';
import {
  AnalyzedMove,
  MoveAnalysis,
  MoveClassification,
  ReviewResult,
} from '../../api/api.types';

function analysis(classification: MoveClassification): MoveAnalysis {
  return {
    bestMove: 'e2e4',
    beforeEvaluation: 30,
    afterEvaluation: 20,
    beforeMateIn: null,
    afterMateIn: null,
    centipawnLoss: 10,
    beforeExpectedPoints: 0.6,
    afterExpectedPoints: 0.58,
    expectedPointsLoss: 0.02,
    classification,
  };
}

function playedMove(
  ply: number,
  moveNumber: number,
  color: 'WHITE' | 'BLACK',
  classification: MoveClassification,
): AnalyzedMove {
  return {
    move: {
      ply,
      moveNumber,
      color,
      playerName: color === 'WHITE' ? 'White Player' : 'Black Player',
      playerRating: 1500,
      san: `m${ply}`,
      uci: 'e2e4',
      beforeFen: '8/8/8/8/8/8/8/8 w - - 0 1',
      afterFen: '8/8/8/8/8/8/8/8 b - - 0 1',
    },
    analysis: analysis(classification),
    brilliantDetails:
      classification === 'BRILLIANT'
        ? { brilliant: true, reason: 'A sound piece sacrifice.', sacrificeValue: 300 }
        : null,
  };
}

const result: ReviewResult = {
  moveCount: 4,
  positions: ['start', 'p1', 'p2', 'p3', 'p4'],
  moves: [
    playedMove(1, 1, 'WHITE', 'BEST'),
    playedMove(2, 1, 'BLACK', 'BLUNDER'),
    playedMove(3, 2, 'WHITE', 'BRILLIANT'),
    playedMove(4, 2, 'BLACK', 'GOOD'),
  ],
  statistics: {
    white: {
      color: 'WHITE',
      playerName: 'White Player',
      playerRating: 1500,
      moveCount: 2,
      classificationCounts: { BEST: 1, BRILLIANT: 1 },
      centipawnLossCount: 2,
      averageCentipawnLoss: 10,
      expectedPointsLossCount: 2,
      averageExpectedPointsLoss: 0.02,
    },
    black: {
      color: 'BLACK',
      playerName: 'Black Player',
      playerRating: 1450,
      moveCount: 2,
      classificationCounts: { BLUNDER: 1, GOOD: 1 },
      centipawnLossCount: 2,
      averageCentipawnLoss: 90,
      expectedPointsLossCount: 2,
      averageExpectedPointsLoss: 0.18,
    },
  },
};

describe('Review', () => {
  let component: ReviewComponent;
  let fixture: ComponentFixture<ReviewComponent>;
  let store: ReviewStore;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReviewComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();

    store = TestBed.inject(ReviewStore);
    fixture = TestBed.createComponent(ReviewComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  function loadResult() {
    store.status.set('completed');
    store.result.set(result);
    fixture.detectChanges();
  }

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('renders the string failure reason returned by the store', async () => {
    store.status.set('failed');
    store.errorMsg.set(
      'Chess engine is unavailable. Set STOCKFISH_PATH to your Stockfish binary and restart the backend.',
    );
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Chess engine is unavailable');
    expect(text).not.toContain('[object Object]');
  });

  it('renders a recovery screen when the analysis times out', async () => {
    store.status.set('timed_out');
    store.errorMsg.set('The analysis timed out on the server.');
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('The analysis timed out on the server.');
  });

  it('renders a recovery screen when the analysis is cancelled', async () => {
    store.status.set('cancelled');
    store.errorMsg.set('The analysis was cancelled.');
    fixture.detectChanges();
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Analysis cancelled');
    expect(text).toContain('The analysis was cancelled.');
  });

  it('wires the failure screen back button to the router', async () => {
    store.status.set('failed');
    store.errorMsg.set('boom');
    fixture.detectChanges();
    await fixture.whenStable();

    const links = fixture.debugElement.queryAll(By.directive(RouterLink));
    expect(links.length).toBeGreaterThan(0);
  });

  it('groups plies into white and black move pairs', () => {
    loadResult();

    const rows = component.moveRows();
    expect(rows.length).toBe(2);
    expect(rows[0].white?.move.san).toBe('m1');
    expect(rows[0].black?.move.san).toBe('m2');
    expect(rows[1].white?.move.san).toBe('m3');
    expect(rows[1].black?.move.san).toBe('m4');
  });

  it('clamps navigation to the first and last ply', () => {
    loadResult();

    expect(component.currentPly()).toBe(0);
    component.prevMove();
    expect(component.currentPly()).toBe(0);

    component.goToEnd();
    expect(component.currentPly()).toBe(4);

    component.nextMove();
    expect(component.currentPly()).toBe(4);

    component.goToStart();
    expect(component.currentPly()).toBe(0);
  });

  it('navigates moves with the right and left arrow keys', () => {
    loadResult();

    component.onKeydown(new KeyboardEvent('keydown', { key: 'ArrowRight' }));
    expect(component.currentPly()).toBe(1);

    component.onKeydown(new KeyboardEvent('keydown', { key: 'ArrowRight' }));
    expect(component.currentPly()).toBe(2);

    component.onKeydown(new KeyboardEvent('keydown', { key: 'ArrowLeft' }));
    expect(component.currentPly()).toBe(1);

    component.onKeydown(new KeyboardEvent('keydown', { key: 'End' }));
    expect(component.currentPly()).toBe(4);

    component.onKeydown(new KeyboardEvent('keydown', { key: 'Home' }));
    expect(component.currentPly()).toBe(0);
  });

  it('ignores arrow keys while typing in an input', () => {
    loadResult();

    const input = document.createElement('input');
    const event = new KeyboardEvent('keydown', { key: 'ArrowRight' });
    Object.defineProperty(event, 'target', { value: input });

    component.onKeydown(event);

    expect(component.currentPly()).toBe(0);
  });

  it('jumps to the next blunder', () => {
    loadResult();

    component.jumpToNextBlunder();

    expect(component.currentPly()).toBe(2);
  });

  it('shows Brilliant evidence for a brilliant move', () => {
    loadResult();
    component.jumpToMove(3);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Brilliant move');
    expect(text).toContain('A sound piece sacrifice.');
    expect(text).toContain('Sacrifice: 300 cp');
  });

  it('summarises Brilliant moves and jumps to one from the summary', () => {
    loadResult();

    const summary = fixture.debugElement.query(By.css('.brilliant-summary'));
    expect(summary).toBeTruthy();
    const text = (summary.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Brilliant moves');
    expect(text).toContain('2. m3');

    const chip = fixture.debugElement.query(By.css('.brilliant-chip'));
    chip.nativeElement.click();
    fixture.detectChanges();

    expect(component.currentPly()).toBe(3);
  });

  it('omits sacrifice values that the server did not provide', () => {
    store.status.set('completed');
    store.result.set({
      ...result,
      moves: result.moves.map((move) =>
        move.move.ply === 3
          ? {
              ...move,
              // Older/partial payloads can omit the optional value entirely.
              brilliantDetails: {
                brilliant: true,
                reason: 'A sound piece sacrifice.',
              } as never,
            }
          : move,
      ),
    });
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('.chip-value'))).toBeNull();

    component.jumpToMove(3);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('A sound piece sacrifice.');
    expect(text).not.toContain('Sacrifice:');
  });

  it('filters the move list to Brilliant moves and restores it', () => {
    loadResult();

    component.toggleBrilliantFilter();
    expect(component.showBrilliantOnly()).toBe(true);
    expect(component.visibleMoveRows().length).toBe(1);
    expect(component.visibleMoveRows()[0].white?.move.ply).toBe(3);

    component.toggleBrilliantFilter();
    expect(component.showBrilliantOnly()).toBe(false);
    expect(component.visibleMoveRows().length).toBe(2);
  });

  it('jumps to the next Brilliant move and wraps around', () => {
    loadResult();

    component.jumpToNextBrilliant();
    expect(component.currentPly()).toBe(3);

    component.jumpToNextBrilliant();
    expect(component.currentPly()).toBe(3);
  });

  it('uses friendly classification labels in the move list', () => {
    loadResult();

    const badges = fixture.debugElement
      .queryAll(By.css('.move-cell .badge'))
      .map((badge) => (badge.nativeElement as HTMLElement).textContent?.trim());

    expect(badges).toContain('Brilliant');
    expect(badges).toContain('Blunder');
  });

  it('omits the Brilliant summary when there are no Brilliant moves', () => {
    store.status.set('completed');
    store.result.set({
      ...result,
      moves: result.moves.map((move) => ({
        ...move,
        analysis: move.analysis
          ? { ...move.analysis, classification: 'GOOD' as const }
          : null,
        brilliantDetails: null,
      })),
    });
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('.brilliant-summary'))).toBeNull();
  });

  it('highlights the last move and check state on the board', () => {
    loadResult();
    component.jumpToMove(2);
    fixture.detectChanges();

    expect(component.lastMoveUci()).toBe('e2e4');
    expect(component.currentFen()).toBe('p2');
  });
});
