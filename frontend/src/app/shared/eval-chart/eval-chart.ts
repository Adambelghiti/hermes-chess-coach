import { Component, input, computed } from '@angular/core';
import { AnalyzedMove } from '../../api/api.types';

/**
 * A compact evaluation graph. Evaluations arrive mover-relative, so Black
 * moves are negated to keep the graph White-relative like the board.
 */
@Component({
  selector: 'app-eval-chart',
  standalone: true,
  templateUrl: './eval-chart.html',
  styleUrl: './eval-chart.scss'
})
export class EvalChartComponent {
  moves = input<AnalyzedMove[]>([]);

  chartData = computed(() => {
    const data: number[] = [50];

    for (const move of this.moves()) {
      const before = move.analysis?.beforeEvaluation;

      if (before === null || before === undefined) {
        data.push(data[data.length - 1]);
        continue;
      }

      const whiteRelative = move.move.color === 'BLACK' ? -before : before;
      const percentage = Math.max(0, Math.min(100, 50 + whiteRelative / 10));
      data.push(percentage);
    }

    return data;
  });

  svgPath = computed(() => {
    const data = this.chartData();
    if (data.length === 0) return '';

    const width = 100;
    const height = 100;
    const y = (value: number) => height - value;

    // A single point cannot be spaced across the width; draw a flat line so
    // the SVG path never contains NaN from a division by zero.
    if (data.length === 1) {
      return `M 0 ${y(data[0])} L ${width} ${y(data[0])}`;
    }

    const step = width / (data.length - 1);

    return data
      .map((value, index) => {
        const x = index * step;
        return `${index === 0 ? 'M' : 'L'} ${x} ${y(value)}`;
      })
      .join(' ');
  });

  /** Filled area under the evaluation line. */
  areaPath = computed(() => {
    const line = this.svgPath();
    if (!line) return '';
    return `${line} L 100 100 L 0 100 Z`;
  });
}
