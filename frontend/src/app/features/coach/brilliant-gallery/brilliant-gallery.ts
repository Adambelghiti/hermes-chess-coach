import { Component, computed, input, signal } from '@angular/core';
import { CoachBrilliant } from '../../../api/api.types';
import { BoardComponent } from '../../../shared/board/board';

@Component({
  selector: 'app-brilliant-gallery',
  standalone: true,
  imports: [BoardComponent],
  templateUrl: './brilliant-gallery.html',
  styleUrl: './brilliant-gallery.scss',
})
export class BrilliantGalleryComponent {
  brilliants = input<CoachBrilliant[]>([]);

  selected = signal<CoachBrilliant | null>(null);
  showAfter = signal(false);

  activeFen = computed(() => {
    const item = this.selected();
    if (!item) return null;
    return this.showAfter() ? item.afterFen : item.beforeFen;
  });

  select(item: CoachBrilliant) {
    this.selected.set(item);
    this.showAfter.set(false);
  }

  togglePosition() {
    this.showAfter.update((value) => !value);
  }

  evaluation(item: CoachBrilliant): string {
    if (item.mateIn != null) {
      return item.mateIn > 0 ? `Mate in ${item.mateIn}` : `Mated in ${Math.abs(item.mateIn)}`;
    }
    if (item.centipawns != null) {
      return `${(item.centipawns / 100).toFixed(2)}`;
    }
    return '—';
  }
}
