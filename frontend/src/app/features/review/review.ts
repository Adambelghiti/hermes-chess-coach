import { Component, HostListener, inject, OnInit, signal, computed } from '@angular/core';
import { ReviewStore } from '../../state/review.store';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { BoardComponent } from '../../shared/board/board';
import { DecimalPipe } from '@angular/common';
import { EvalChartComponent } from '../../shared/eval-chart/eval-chart';
import {
  AnalyzedMove,
  MoveClassification,
  PlayerStatistics,
} from '../../api/api.types';

interface MoveRow {
  moveNumber: number;
  white: AnalyzedMove | null;
  black: AnalyzedMove | null;
}

@Component({
  selector: 'app-review',
  standalone: true,
  imports: [BoardComponent, RouterLink, DecimalPipe, EvalChartComponent],
  templateUrl: './review.html',
  styleUrl: './review.scss',
})
export class ReviewComponent implements OnInit {
  public reviewStore = inject(ReviewStore);
  private route = inject(ActivatedRoute);

  /** 0 is the starting position; 1..n are the plies played. */
  public currentPly = signal(0);

  readonly classifications: MoveClassification[] = [
    'BRILLIANT',
    'BEST',
    'EXCELLENT',
    'GOOD',
    'INACCURACY',
    'MISTAKE',
    'BLUNDER',
  ];

  readonly classificationLabels: Record<MoveClassification, string> = {
    BRILLIANT: 'Brilliant',
    BEST: 'Best',
    EXCELLENT: 'Excellent',
    GOOD: 'Good',
    INACCURACY: 'Inaccuracy',
    MISTAKE: 'Mistake',
    BLUNDER: 'Blunder',
  };

  moves = computed(() => this.reviewStore.result()?.moves ?? []);

  positions = computed(() => this.reviewStore.result()?.positions ?? []);

  playerCards = computed<PlayerStatistics[]>(() => {
    const statistics = this.reviewStore.result()?.statistics;
    return statistics ? [statistics.white, statistics.black] : [];
  });

  maxPly = computed(() => {
    const positions = this.positions();
    if (positions.length > 0) return positions.length - 1;
    return this.moves().length;
  });

  currentFen = computed(
    () =>
      this.positions()[this.currentPly()] ??
      this.positions()[0] ??
      '8/8/8/8/8/8/8/8 w - - 0 1',
  );

  lastMoveUci = computed(() => {
    const ply = this.currentPly();
    if (ply <= 0) return null;
    return this.moves()[ply - 1]?.move.uci ?? null;
  });

  selectedMove = computed<AnalyzedMove | null>(() => {
    const ply = this.currentPly();
    if (ply <= 0) return null;
    return this.moves()[ply - 1] ?? null;
  });

  moveRows = computed<MoveRow[]>(() => {
    const rows = new Map<number, MoveRow>();

    for (const move of this.moves()) {
      const moveNumber = move.move.moveNumber;
      let row = rows.get(moveNumber);

      if (!row) {
        row = { moveNumber, white: null, black: null };
        rows.set(moveNumber, row);
      }

      if (move.move.color === 'WHITE') {
        row.white = move;
      } else {
        row.black = move;
      }
    }

    return [...rows.values()].sort((a, b) => a.moveNumber - b.moveNumber);
  });

  hasBlunder = computed(() =>
    this.moves().some((move) => move.analysis?.classification === 'BLUNDER'),
  );

  brilliantMoves = computed(() =>
    this.moves().filter(
      (move) =>
        move.analysis?.classification === 'BRILLIANT' ||
        move.brilliantDetails?.brilliant === true,
    ),
  );

  hasBrilliant = computed(() => this.brilliantMoves().length > 0);

  showBrilliantOnly = signal(false);

  visibleMoveRows = computed<MoveRow[]>(() => {
    const rows = this.moveRows();
    if (!this.showBrilliantOnly()) return rows;

    return rows
      .map((row) => ({
        moveNumber: row.moveNumber,
        white: this.isBrilliantMove(row.white) ? row.white : null,
        black: this.isBrilliantMove(row.black) ? row.black : null,
      }))
      .filter((row) => row.white !== null || row.black !== null);
  });

  ngOnInit() {
    this.route.paramMap.subscribe((params) => {
      const id = params.get('id');
      if (id && id !== 'current') {
        // Re-attach on refresh and reset the board when switching jobs.
        this.currentPly.set(0);
        this.reviewStore.resumeAnalysis(id);
      }
    });
  }

  @HostListener('window:keydown', ['$event'])
  onKeydown(event: KeyboardEvent) {
    if (event.defaultPrevented) return;

    const target = event.target as HTMLElement | null;
    if (
      target &&
      (target.tagName === 'INPUT' ||
        target.tagName === 'TEXTAREA' ||
        target.tagName === 'SELECT' ||
        target.isContentEditable)
    ) {
      return;
    }

    if (event.altKey || event.ctrlKey || event.metaKey) return;

    switch (event.key) {
      case 'ArrowRight':
        event.preventDefault();
        this.nextMove();
        break;
      case 'ArrowLeft':
        event.preventDefault();
        this.prevMove();
        break;
      case 'Home':
        event.preventDefault();
        this.goToStart();
        break;
      case 'End':
        event.preventDefault();
        this.goToEnd();
        break;
    }
  }

  goToStart() {
    this.currentPly.set(0);
  }

  goToEnd() {
    this.currentPly.set(this.maxPly());
  }

  prevMove() {
    this.currentPly.update((ply) => Math.max(0, ply - 1));
  }

  nextMove() {
    this.currentPly.update((ply) => Math.min(this.maxPly(), ply + 1));
  }

  jumpToMove(ply: number) {
    this.currentPly.set(Math.min(this.maxPly(), Math.max(0, ply)));
  }

  jumpToNextBlunder() {
    this.jumpToNext(
      (move) => move.analysis?.classification === 'BLUNDER',
    );
  }

  jumpToNextBrilliant() {
    this.jumpToNext((move) => this.isBrilliantMove(move));
  }

  toggleBrilliantFilter() {
    this.showBrilliantOnly.update((value) => !value);
  }

  private jumpToNext(predicate: (move: AnalyzedMove) => boolean) {
    const moves = this.moves();
    const current = this.currentPly();
    const next =
      moves.find((move) => move.move.ply > current && predicate(move)) ??
      moves.find(predicate);

    if (next) {
      this.currentPly.set(next.move.ply);
    }
  }

  private isBrilliantMove(move: AnalyzedMove | null): boolean {
    return (
      move !== null &&
      (move.analysis?.classification === 'BRILLIANT' ||
        move.brilliantDetails?.brilliant === true)
    );
  }

  count(statistics: PlayerStatistics, classification: MoveClassification): number {
    return statistics.classificationCounts[classification] ?? 0;
  }

  formatEvaluation(cp: number | null, mateIn: number | null): string {
    if (mateIn !== null && mateIn !== undefined) {
      return `#${mateIn}`;
    }
    if (cp === null || cp === undefined) {
      return '—';
    }
    const pawns = cp / 100;
    return `${pawns >= 0 ? '+' : ''}${pawns.toFixed(2)}`;
  }
}
