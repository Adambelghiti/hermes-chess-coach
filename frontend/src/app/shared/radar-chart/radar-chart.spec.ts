import { TestBed } from '@angular/core/testing';
import { RadarChartComponent } from './radar-chart';
import { CoachRadarMetric } from '../../api/api.types';

const metrics: CoachRadarMetric[] = [
  { key: 'OPENING', label: 'Opening', count: 1, value: 25 },
  { key: 'MIDDLEGAME', label: 'Middlegame', count: 2, value: 50 },
  { key: 'ENDGAME', label: 'Endgame', count: 1, value: 25 },
];

describe('RadarChartComponent', () => {
  async function create(baseline: CoachRadarMetric[] = []) {
    await TestBed.configureTestingModule({ imports: [RadarChartComponent] }).compileComponents();
    const fixture = TestBed.createComponent(RadarChartComponent);
    fixture.componentRef.setInput('metrics', metrics);
    fixture.componentRef.setInput('baseline', baseline);
    fixture.componentRef.setInput('baselineLabel', '30-day baseline');
    fixture.detectChanges();
    return fixture;
  }

  it('describes the strongest signal for assistive technology', async () => {
    const fixture = await create();
    const component = fixture.componentInstance;

    expect(component.ariaLabel()).toContain('Middlegame');
    expect(component.ariaLabel()).toContain('50 percent');

    const svg = (fixture.nativeElement as HTMLElement).querySelector('svg');
    expect(svg?.getAttribute('role')).toBe('img');
    expect(svg?.getAttribute('aria-label')).toBe(component.ariaLabel());
    expect(svg?.querySelector('title')?.textContent).toBe(component.ariaLabel());
  });

  it('mentions the baseline when one is provided', async () => {
    const fixture = await create([
      { key: 'OPENING', label: 'Opening', count: 1, value: 40 },
      { key: 'MIDDLEGAME', label: 'Middlegame', count: 1, value: 30 },
      { key: 'ENDGAME', label: 'Endgame', count: 1, value: 30 },
    ]);

    expect(fixture.componentInstance.ariaLabel()).toContain('30-day baseline');
  });
});
