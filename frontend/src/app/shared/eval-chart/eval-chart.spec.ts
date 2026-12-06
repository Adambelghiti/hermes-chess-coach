import { ComponentFixture, TestBed } from '@angular/core/testing';

import { EvalChartComponent } from './eval-chart';
import { AnalyzedMove } from '../../api/api.types';

function analyzedMove(
  color: 'WHITE' | 'BLACK',
  beforeEvaluation: number | null,
): AnalyzedMove {
  return {
    move: {
      ply: 1,
      moveNumber: 1,
      color,
      playerName: null,
      playerRating: null,
      san: 'e4',
      uci: 'e2e4',
      beforeFen: '8/8/8/8/8/8/8/8 w - - 0 1',
      afterFen: '8/8/8/8/8/8/8/8 b - - 0 1',
    },
    analysis: beforeEvaluation === null
      ? null
      : {
          bestMove: 'e2e4',
          beforeEvaluation,
          afterEvaluation: beforeEvaluation,
          beforeMateIn: null,
          afterMateIn: null,
          centipawnLoss: 0,
          beforeExpectedPoints: 0.5,
          afterExpectedPoints: 0.5,
          expectedPointsLoss: 0,
          classification: 'BEST',
        },
  };
}

describe('EvalChartComponent', () => {
  let component: EvalChartComponent;
  let fixture: ComponentFixture<EvalChartComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [EvalChartComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(EvalChartComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('starts on the equal midline', () => {
    expect(component.chartData()[0]).toBe(50);
  });

  it('plots the evaluation of every analysed move instead of a flat line', () => {
    fixture.componentRef.setInput('moves', [
      analyzedMove('WHITE', 300),
      analyzedMove('BLACK', 200),
      analyzedMove('WHITE', -400),
    ]);
    fixture.detectChanges();

    // White +300cp => 80%; Black +200cp for Black => -200cp for White => 30%;
    // White -400cp => 10%.
    expect(component.chartData()).toEqual([50, 80, 30, 10]);
  });

  it('clamps evaluations outside the display range', () => {
    fixture.componentRef.setInput('moves', [
      analyzedMove('WHITE', 5000),
      analyzedMove('WHITE', -5000),
    ]);
    fixture.detectChanges();

    expect(component.chartData()).toEqual([50, 100, 0]);
  });

  it('keeps the previous value for a move without analysis', () => {
    fixture.componentRef.setInput('moves', [
      analyzedMove('WHITE', 100),
      analyzedMove('BLACK', null),
    ]);
    fixture.detectChanges();

    expect(component.chartData()).toEqual([50, 60, 60]);
  });

  it('produces a drawable path with no NaN for an empty game', () => {
    const path = component.svgPath();

    expect(path).not.toContain('NaN');
    expect(path.startsWith('M')).toBe(true);
  });

  it('produces a drawable path with no NaN for a single point', () => {
    fixture.componentRef.setInput('moves', [analyzedMove('WHITE', 100)]);
    fixture.detectChanges();

    const path = component.svgPath();

    expect(path).not.toContain('NaN');
    expect(path).toContain('M');
    expect(path).toContain('L');
  });

  it('closes the area under the line for the gradient fill', () => {
    fixture.componentRef.setInput('moves', [analyzedMove('WHITE', 100)]);
    fixture.detectChanges();

    const area = component.areaPath();

    expect(area).not.toContain('NaN');
    expect(area.trim().endsWith('Z')).toBe(true);
  });

  it('exposes an accessible label and title for the chart', () => {
    const svg = (fixture.nativeElement as HTMLElement).querySelector('svg');

    expect(svg?.getAttribute('role')).toBe('img');
    expect(svg?.getAttribute('aria-label')).toBe('Evaluation graph');
    expect(svg?.querySelector('title')?.textContent).toContain('Evaluation graph');
  });
});
