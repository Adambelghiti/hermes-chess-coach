import { ComponentFixture, TestBed } from '@angular/core/testing';

import { EvalChartComponent } from './eval-chart';

describe('EvalChart', () => {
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
});
