import { TestBed } from '@angular/core/testing';
import { TrendChartComponent } from './trend-chart';
import { CoachTrendPoint } from '../../api/api.types';

function point(date: string, cpl: number | null, mistakes: number | null = cpl): CoachTrendPoint {
  return {
    date,
    games: cpl == null ? 0 : 1,
    moves: cpl == null ? 0 : 40,
    mistakes: 0,
    blunders: 0,
    brilliantMoves: 0,
    averageCentipawnLoss: cpl,
    mistakesPer100Moves: mistakes,
  };
}

describe('TrendChartComponent', () => {
  async function create(points: CoachTrendPoint[]) {
    await TestBed.configureTestingModule({ imports: [TrendChartComponent] }).compileComponents();
    const fixture = TestBed.createComponent(TrendChartComponent);
    fixture.componentRef.setInput('points', points);
    fixture.detectChanges();
    return fixture;
  }

  it('plots only days with data while keeping calendar gaps', async () => {
    const fixture = await create([
      point('2026-01-01', 40),
      point('2026-01-02', null),
      point('2026-01-03', 80),
      point('2026-01-04', 60),
    ]);
    const component = fixture.componentInstance;

    expect(component.values().length).toBe(3);
    expect(component.series().length).toBe(2);
    expect(component.maxValue()).toBe(80);
    expect(component.last()?.value).toBe(60);
    expect(component.average()).toBe(60);
    expect(component.coordinateX(3)).toBeGreaterThan(component.coordinateX(2));
  });

  it('describes the latest and average values for assistive technology', async () => {
    const fixture = await create([point('2026-01-01', 40), point('2026-01-02', 80)]);
    const component = fixture.componentInstance;

    expect(component.ariaLabel()).toContain('Latest 80 CPL');
    expect(component.ariaLabel()).toContain('average 60 CPL');
    expect((fixture.nativeElement as HTMLElement).querySelector('polyline')).toBeTruthy();
  });

  it('switches to the mistakes-per-100-moves series and reports empty data', async () => {
    const fixture = await create([point('2026-01-01', 40, 5), point('2026-01-02', 80, 10)]);
    fixture.componentRef.setInput('metric', 'mistakesPer100Moves');
    fixture.componentRef.setInput('label', 'Mistakes per 100 moves');
    fixture.detectChanges();

    expect(fixture.componentInstance.last()?.value).toBe(10);
    expect(fixture.componentInstance.ariaLabel()).toContain('Mistakes per 100 moves');
    expect(fixture.componentInstance.ariaLabel()).toContain('Latest 10');
  });
});
