import { Component, computed, input } from '@angular/core';
import { CoachCompare } from '../../../api/api.types';

interface CompareRow {
  label: string;
  from: number | null;
  to: number | null;
  delta: number | null;
  better: 'higher' | 'lower' | 'neutral';
}

@Component({
  selector: 'app-compare-days',
  standalone: true,
  templateUrl: './compare-days.html',
  styleUrl: './compare-days.scss',
})
export class CompareDaysComponent {
  compare = input<CoachCompare | null>(null);

  rows = computed<CompareRow[]>(() => {
    const data = this.compare();
    if (!data) return [];
    const from = data.fromInsights;
    const to = data.toInsights;
    return [
      row('Games', from.games, to.games, 'neutral'),
      row('Flagged moves', from.flaggedMoves, to.flaggedMoves, 'lower'),
      row('Mistakes', from.daily?.mistakes ?? null, to.daily?.mistakes ?? null, 'lower'),
      row('Blunders', from.daily?.blunders ?? null, to.daily?.blunders ?? null, 'lower'),
      row('Brilliants', from.daily?.brilliantMoves ?? null, to.daily?.brilliantMoves ?? null, 'higher'),
      row(
        'Average CPL',
        from.daily?.averageCentipawnLoss ?? null,
        to.daily?.averageCentipawnLoss ?? null,
        'lower',
      ),
    ];
  });

  deltaClass(row: CompareRow): string {
    if (row.delta == null || row.delta === 0 || row.better === 'neutral') return '';
    const improved = row.better === 'lower' ? row.delta < 0 : row.delta > 0;
    return improved ? 'improved' : 'worse';
  }
}

function row(
  label: string,
  from: number | null,
  to: number | null,
  better: 'higher' | 'lower' | 'neutral',
): CompareRow {
  const delta = from == null || to == null ? null : to - from;
  return { label, from, to, delta, better };
}
