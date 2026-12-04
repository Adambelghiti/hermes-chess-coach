import { Component, computed, input } from '@angular/core';
import { CoachRadarMetric } from '../../api/api.types';

interface RadarAxis {
  key: string;
  label: string;
  value: number;
  count: number;
  x: number;
  y: number;
  labelX: number;
  labelY: number;
  anchor: 'start' | 'middle' | 'end';
}

interface RadarPoint {
  x: number;
  y: number;
}

@Component({
  selector: 'app-radar-chart',
  standalone: true,
  templateUrl: './radar-chart.html',
  styleUrl: './radar-chart.scss',
})
export class RadarChartComponent {
  metrics = input<CoachRadarMetric[]>([]);
  baseline = input<CoachRadarMetric[]>([]);
  baselineLabel = input('baseline');

  private readonly center = 160;
  private readonly radius = 108;
  private readonly labelRadius = 138;

  axes = computed<RadarAxis[]>(() => {
    const metrics = this.metrics();
    const count = metrics.length || 1;
    return metrics.map((metric, index) => {
      const angle = -Math.PI / 2 + (index * 2 * Math.PI) / count;
      const cosine = Math.cos(angle);
      const sine = Math.sin(angle);
      const value = Math.max(0, Math.min(100, metric.value));
      return {
        key: metric.key,
        label: metric.label,
        value,
        count: metric.count,
        x: this.center + cosine * this.radius,
        y: this.center + sine * this.radius,
        labelX: this.center + cosine * this.labelRadius,
        labelY: this.center + sine * this.labelRadius,
        anchor: cosine > 0.25 ? 'start' : cosine < -0.25 ? 'end' : 'middle',
      };
    });
  });

  dataPoints = computed<RadarPoint[]>(() =>
    this.axes().map((axis) => {
      const ratio = axis.value / 100;
      return {
        x: this.center + (axis.x - this.center) * ratio,
        y: this.center + (axis.y - this.center) * ratio,
      };
    }),
  );

  polygon = computed(() =>
    this.dataPoints()
      .map((point) => `${point.x.toFixed(1)},${point.y.toFixed(1)}`)
      .join(' '),
  );

  hasBaseline = computed(() => this.baseline().some((metric) => metric.value > 0));

  baselinePoints = computed<RadarPoint[]>(() => {
    const byKey = new Map(this.baseline().map((metric) => [metric.key, metric]));
    return this.axes().map((axis) => {
      const value = Math.max(0, Math.min(100, byKey.get(axis.key)?.value ?? 0));
      const ratio = value / 100;
      return {
        x: this.center + (axis.x - this.center) * ratio,
        y: this.center + (axis.y - this.center) * ratio,
      };
    });
  });

  baselinePolygon = computed(() =>
    this.baselinePoints()
      .map((point) => `${point.x.toFixed(1)},${point.y.toFixed(1)}`)
      .join(' '),
  );

  rings = computed(() =>
    [0.25, 0.5, 0.75, 1].map((scale) =>
      this.axes()
        .map((axis) => {
          const x = this.center + (axis.x - this.center) * scale;
          const y = this.center + (axis.y - this.center) * scale;
          return `${x.toFixed(1)},${y.toFixed(1)}`;
        })
        .join(' '),
    ),
  );

  topWeakness = computed(() => {
    const ranked = this.metrics()
      .filter((metric) => metric.value > 0)
      .sort((left, right) => right.value - left.value);
    return ranked.length === 0 ? null : ranked[0];
  });

  ariaLabel = computed(() => {
    const top = this.topWeakness();
    const base = top
      ? `Weakness radar. Strongest signal: ${top.label}, ${top.value} percent of flagged moves.`
      : 'Weakness radar with no flagged moves yet.';
    return this.hasBaseline()
      ? `${base} Compared with the ${this.baselineLabel()}.`
      : base;
  });
}
