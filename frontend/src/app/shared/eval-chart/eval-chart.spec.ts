import { ComponentFixture, TestBed } from '@angular/core/testing';

import { EvalChart } from './eval-chart';

describe('EvalChart', () => {
  let component: EvalChart;
  let fixture: ComponentFixture<EvalChart>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [EvalChart],
    }).compileComponents();

    fixture = TestBed.createComponent(EvalChart);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
