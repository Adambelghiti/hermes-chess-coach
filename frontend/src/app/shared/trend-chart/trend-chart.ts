import { Component, computed, input } from '@angular/core';
import { CoachTrendPoint } from '../../api/api.types';

type TrendMetric = 'averageCentipawnLoss' | 'mistakesPer100Moves';

interface TrendValue {
  index: number;
  date: string;
  value: number;
}

interface TrendSeries {
  points: string;
  values: TrendValue[];
}

@Component({
  selector: 'app-trend-chart',
  standalone: true,
  templateUrl: './trend-chart.html',
  styleUrl: './trend-chart.scss',
})
export class TrendChartComponent {
  points = input<CoachTrendPoint[]>([]);
  metric = input<TrendMetric>('averageCentipawnLoss');
  label = input('Average CPL');
  unit = input('CPL');
  tone = input<'accent' | 'bronze'>('accent');

  private readonly width = 600;
  private readonly height = 170;
  private readonly left = 18;
  private readonly right = 18;
  private readonly top = 18;
  private readonly bottom = 28;

  values = computed<TrendValue[]>(() =>
    this.points().flatMap((point, index) => {
      const value = point[this.metric()];
      return value == null ? [] : [{ index, date: point.date, value }];
    }),
  );

  maxValue = computed(() => {
    const value = this.values().reduce((max, item) => Math.max(max, item.value), 0);
    if (value <= 1) return 1;
    const step = value <= 10 ? 1 : value <= 50 ? 5 : value <= 200 ? 10 : 50;
    return Math.ceil(value / step) * step;
  });

  series = computed<TrendSeries[]>(() => {
    const groups: TrendValue[][] = [];
    let current: TrendValue[] = [];
    for (const value of this.values()) {
      if (current.length > 0 && value.index !== current[current.length - 1].index + 1) {
        groups.push(current);
        current = [];
      }
      current.push(value);
    }
    if (current.length > 0) groups.push(current);
    return groups.map((values) => ({
      values,
      points: values.map((value) => this.coordinate(value)).join(' '),
    }));
  });

  grid = computed(() =>
    [0.25, 0.5, 0.75, 1].map((ratio) => ({
      y: this.y(ratio * this.maxValue()),
      label: Math.round(ratio * this.maxValue()),
    })),
  );

  last = computed(() => {
    const values = this.values();
    return values.length === 0 ? null : values[values.length - 1];
  });

  average = computed(() => {
    const values = this.values();
    if (values.length === 0) return null;
    const total = values.reduce((sum, item) => sum + item.value, 0);
    return Math.round((total / values.length) * 10) / 10;
  });

  ariaLabel = computed(() => {
    const last = this.last();
    const average = this.average();
    if (!last || average == null) {
      return `${this.label()} chart with no data yet.`;
    }
    return `${this.label()} trend. Latest ${last.value} ${this.unit()}, average ${average} ${this.unit()}.`;
  });

  private coordinate(value: TrendValue): string {
    return `${this.coordinateX(value.index).toFixed(1)},${this.coordinateY(value.value).toFixed(1)}`;
  }

  coordinateX(index: number): number {
    const count = this.points().length;
    const ratio = count <= 1 ? 0.5 : index / (count - 1);
    return this.left + ratio * (this.width - this.left - this.right);
  }

  coordinateY(value: number): number {
    return this.y(value);
  }

  private y(value: number): number {
    const ratio = this.maxValue() === 0 ? 0 : value / this.maxValue();
    return this.top + (1 - ratio) * (this.height - this.top - this.bottom);
  }
}
