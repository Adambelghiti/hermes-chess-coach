import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Chess } from 'chess.js';
import { CoachApiService } from '../../api/coach-api.service';
import {
  CoachAccountsResponse,
  CoachBrilliant,
  CoachCompare,
  CoachFollowUp,
  CoachInsights,
  CoachNarrative,
  CoachPuzzle,
  CoachPuzzleAttempt,
  CoachPuzzlesResponse,
  CoachRefreshStatus,
  CoachTrainingPlan,
  PracticeGame,
  PracticePlayedMove,
} from '../../api/api.types';
import { BoardComponent } from '../../shared/board/board';
import { RadarChartComponent } from '../../shared/radar-chart/radar-chart';
import { TrendChartComponent } from '../../shared/trend-chart/trend-chart';
import { OpeningSessionReportComponent } from './opening-session-report/opening-session-report';
import { BrilliantGalleryComponent } from './brilliant-gallery/brilliant-gallery';
import { CompareDaysComponent } from './compare-days/compare-days';
import { NarrativePanelComponent } from './narrative-panel/narrative-panel';
import { TrainingPlanComponent } from './training-plan/training-plan';
import { toApiError } from '../../core/http-errors';

type CoachTab = 'insights' | 'gallery' | 'compare' | 'puzzles' | 'practice';

interface PracticeMoveRow extends PracticePlayedMove {
  san: string;
  label: string;
}

interface HeatCell {
  key: string;
  count: number;
  level: number;
}

@Component({
  selector: 'app-coach',
  standalone: true,
  imports: [
    FormsModule,
    BoardComponent,
    RadarChartComponent,
    TrendChartComponent,
    OpeningSessionReportComponent,
    BrilliantGalleryComponent,
    CompareDaysComponent,
    NarrativePanelComponent,
    TrainingPlanComponent,
  ],
  templateUrl: './coach.html',
  styleUrl: './coach.scss',
})
export class CoachComponent implements OnInit, OnDestroy {
  private api = inject(CoachApiService);
  private refreshTimer: ReturnType<typeof setInterval> | null = null;

  tab = signal<CoachTab>('insights');
  accounts = signal<CoachAccountsResponse | null>(null);
  refreshStatus = signal<CoachRefreshStatus | null>(null);
  insights = signal<CoachInsights | null>(null);
  loading = signal(false);
  error = signal<string | null>(null);

  minRating = signal<number | null>(null);
  maxRating = signal<number | null>(null);
  selectedDate = signal<string | null>(null);
  trendDays = signal<number>(30);

  puzzles = signal<CoachPuzzlesResponse | null>(null);
  puzzleLoading = signal(false);
  puzzleError = signal<string | null>(null);
  activePuzzle = signal<CoachPuzzle | null>(null);
  puzzleAttempt = signal<CoachPuzzleAttempt | null>(null);
  puzzleBusy = signal(false);
  puzzleSelected = signal<string | null>(null);
  puzzleTargets = signal<string[]>([]);

  narrative = signal<CoachNarrative | null>(null);
  narrativeLoading = signal(false);
  narrativeError = signal<string | null>(null);
  followUpQuestion = signal('');
  followUp = signal<CoachFollowUp | null>(null);
  followUpLoading = signal(false);
  followUpError = signal<string | null>(null);

  brilliants = signal<CoachBrilliant[]>([]);
  brilliantsLoading = signal(false);
  brilliantsError = signal<string | null>(null);

  compare = signal<CoachCompare | null>(null);
  compareLoading = signal(false);
  compareError = signal<string | null>(null);
  compareFrom = signal<string | null>(null);
  compareTo = signal<string | null>(null);

  trainingPlan = signal<CoachTrainingPlan | null>(null);
  trainingLoading = signal(false);
  trainingBusy = signal(false);
  trainingError = signal<string | null>(null);

  practiceRating = signal(1200);
  practiceColor = signal<'white' | 'black'>('white');
  practice = signal<PracticeGame | null>(null);
  practiceBusy = signal(false);
  practiceError = signal<string | null>(null);
  selectedSquare = signal<string | null>(null);
  legalTargets = signal<string[]>([]);

  refreshing = computed(() => this.refreshStatus()?.state === 'RUNNING');
  configured = computed(() => this.accounts()?.configured === true);

  refreshPercent = computed(() => {
    const status = this.refreshStatus();
    if (!status || status.total <= 0) return 0;
    return Math.round((status.completed / status.total) * 100);
  });

  configuredAccounts = computed(() => this.accounts()?.accounts ?? []);

  displayDate = computed(() => this.selectedDate() ?? this.insights()?.date ?? '');

  trend = computed(() => this.insights()?.trend ?? []);
  baselineRadar = computed(() => this.insights()?.baselineRadar ?? []);
  baselineLabel = computed(() => `${this.trendDays()}-day baseline`);

  puzzleOrientation = computed<'white' | 'black'>(() =>
    this.activePuzzle()?.color === 'BLACK' ? 'black' : 'white',
  );

  puzzleLine = computed(() => this.puzzleAttempt()?.lineSan ?? []);

  focus = computed(() => {
    const ranked = (this.insights()?.radar ?? [])
      .filter((metric) => metric.value > 0)
      .sort((left, right) => right.value - left.value);
    return ranked.length === 0 ? null : ranked[0];
  });

  maxOpening = computed(() => this.maxCount(this.insights()?.openings.map((item) => item.count) ?? []));
  maxMoveNumber = computed(() => this.maxCount(this.insights()?.moveNumbers.map((item) => item.count) ?? []));
  maxPiece = computed(() => this.maxCount(this.insights()?.pieces.map((item) => item.count) ?? []));
  maxPattern = computed(() => this.maxCount(this.insights()?.patterns.map((item) => item.count) ?? []));
  maxPhase = computed(() =>
    this.maxCount(
      (this.insights()?.phases ?? []).flatMap((phase) => [phase.white, phase.black]),
    ),
  );

  heatmapRows = computed<HeatCell[][]>(() => {
    const counts = new Map(
      (this.insights()?.squares ?? []).map((square) => [square.key, square.count]),
    );
    const max = this.maxCount([...counts.values()]);
    const rows: HeatCell[][] = [];
    for (let rank = 8; rank >= 1; rank--) {
      const row: HeatCell[] = [];
      for (const file of 'abcdefgh') {
        const key = `${file}${rank}`;
        const count = counts.get(key) ?? 0;
        row.push({ key, count, level: max === 0 ? 0 : count / max });
      }
      rows.push(row);
    }
    return rows;
  });

  practiceOrientation = computed<'white' | 'black'>(() =>
    this.practice()?.playerColor === 'BLACK' ? 'black' : 'white',
  );

  practiceInteractive = computed(() => {
    const game = this.practice();
    return !!game && game.status === 'ACTIVE' && game.turn === game.playerColor;
  });

  practiceLastMove = computed(() => {
    const moves = this.practice()?.moves ?? [];
    return moves.length === 0 ? null : moves[moves.length - 1].uci;
  });

  practiceLastClass = computed(() => {
    const moves = this.practice()?.moves ?? [];
    return moves.length === 0 ? null : moves[moves.length - 1].classification;
  });

  feedbackMove = computed(() => {
    const game = this.practice();
    if (!game) return null;
    for (let index = game.moves.length - 1; index >= 0; index--) {
      if (game.moves[index].color === game.playerColor) {
        return game.moves[index];
      }
    }
    return null;
  });

  practiceMoveRows = computed<PracticeMoveRow[]>(() => {
    const game = new Chess();
    return (this.practice()?.moves ?? []).map((move) => {
      let san = move.uci;
      try {
        const played = game.move({
          from: move.uci.slice(0, 2),
          to: move.uci.slice(2, 4),
          promotion: move.uci.length > 4 ? move.uci[4] : undefined,
        });
        san = played?.san ?? move.uci;
      } catch {
        // Keep the UCI if the local replay ever disagrees with the server.
      }
      return {
        ...move,
        san,
        label: `${move.moveNumber}${move.color === 'WHITE' ? '.' : '…'} ${san}`,
      };
    });
  });

  practiceStatus = computed(() => {
    const game = this.practice();
    if (!game) return null;
    if (game.status === 'ACTIVE') {
      return game.turn === game.playerColor ? 'Your move' : 'Engine thinking…';
    }
    if (game.result === 'DRAW') return 'Draw';
    if (game.status === 'RESIGNED') return 'You resigned';
    return game.result === `${game.playerColor}_WINS` ? 'You won' : 'Engine won';
  });

  ngOnInit() {
    this.loadAccounts();
  }

  ngOnDestroy() {
    this.clearRefreshTimer();
  }

  setTab(tab: CoachTab) {
    this.tab.set(tab);
    if (tab === 'puzzles' && !this.puzzles()) {
      this.loadPuzzles();
    }
    if (tab === 'gallery' && this.brilliants().length === 0) {
      this.loadBrilliants();
    }
    if (tab === 'compare') {
      const day = this.displayDate();
      if (!this.compareFrom()) this.compareFrom.set(day || null);
      if (!this.compareTo()) this.compareTo.set(day || null);
      this.loadCompare();
    }
  }

  loadBrilliants() {
    if (!this.configured()) return;
    this.brilliantsLoading.set(true);
    this.brilliantsError.set(null);
    this.api.getCoachBrilliants(this.minRating(), this.maxRating(), 50).subscribe({
      next: (brilliants) => {
        this.brilliants.set(brilliants);
        this.brilliantsLoading.set(false);
      },
      error: (failure) => {
        this.brilliantsLoading.set(false);
        this.brilliantsError.set(toApiError(failure).message);
      },
    });
  }

  loadCompare() {
    if (!this.configured()) return;
    const from = this.compareFrom() ?? this.displayDate();
    const to = this.compareTo() ?? this.displayDate();
    if (!from || !to) return;
    this.compareLoading.set(true);
    this.compareError.set(null);
    this.api
      .compareCoachInsights(from, to, this.minRating(), this.maxRating(), this.trendDays())
      .subscribe({
        next: (compare) => {
          this.compare.set(compare);
          this.compareLoading.set(false);
        },
        error: (failure) => {
          this.compareLoading.set(false);
          this.compareError.set(toApiError(failure).message);
        },
      });
  }

  setTrendDays(days: number) {
    if (days === this.trendDays()) return;
    this.trendDays.set(days);
    this.loadInsights();
  }

  loadAccounts() {
    this.api.getCoachAccounts().subscribe({
      next: (accounts) => {
        this.accounts.set(accounts);
        this.refreshStatus.set(accounts.refresh);
        if (accounts.refresh.state === 'RUNNING') {
          this.startRefreshPolling();
        } else {
          this.loadInsights();
        }
      },
      error: (failure) => this.error.set(toApiError(failure).message),
    });
  }

  loadInsights() {
    if (!this.configured()) return;
    this.loading.set(true);
    this.error.set(null);
    this.api
      .getCoachInsights(
        this.minRating(),
        this.maxRating(),
        this.selectedDate(),
        this.trendDays(),
      )
      .subscribe({
        next: (insights) => {
          this.insights.set(insights);
          this.loading.set(false);
          this.loadNarrative(insights.date);
          this.loadTraining(insights.date);
        },
        error: (failure) => {
          this.loading.set(false);
          this.error.set(toApiError(failure).message);
        },
      });
  }

  onDateChange(value: string) {
    this.selectedDate.set(value || null);
    this.loadInsights();
  }

  previousDay() {
    this.selectedDate.set(null);
    this.loadInsights();
  }

  loadNarrative(date: string | null = this.selectedDate()) {
    if (!this.configured()) return;
    this.narrativeLoading.set(true);
    this.narrativeError.set(null);
    this.followUp.set(null);
    this.followUpError.set(null);
    this.api.getCoachNarrative(this.minRating(), this.maxRating(), date).subscribe({
      next: (narrative) => {
        this.narrative.set(narrative);
        this.narrativeLoading.set(false);
      },
      error: (failure) => {
        this.narrativeLoading.set(false);
        this.narrativeError.set(toApiError(failure).message);
      },
    });
  }

  askCoach() {
    const question = this.followUpQuestion().trim();
    if (!this.configured() || !question || this.followUpLoading()) return;
    this.followUpLoading.set(true);
    this.followUpError.set(null);
    this.api
      .askCoachFollowUp(question, this.displayDate(), this.minRating(), this.maxRating())
      .subscribe({
        next: (answer) => {
          this.followUp.set(answer);
          this.followUpLoading.set(false);
        },
        error: (failure) => {
          this.followUpLoading.set(false);
          this.followUpError.set(toApiError(failure).message);
        },
      });
  }

  loadTraining(date: string | null = this.selectedDate()) {
    if (!this.configured()) return;
    this.trainingLoading.set(true);
    this.trainingError.set(null);
    this.api.getCoachTraining(date, this.minRating(), this.maxRating()).subscribe({
      next: (plan) => {
        this.trainingPlan.set(plan);
        this.trainingLoading.set(false);
      },
      error: (failure) => {
        this.trainingLoading.set(false);
        this.trainingError.set(toApiError(failure).message);
      },
    });
  }

  completeDrill(drillId: string) {
    if (!this.configured() || this.trainingBusy()) return;
    this.trainingBusy.set(true);
    this.trainingError.set(null);
    this.api
      .completeCoachDrill(drillId, this.displayDate(), this.minRating(), this.maxRating())
      .subscribe({
        next: (plan) => {
          this.trainingPlan.set(plan);
          this.trainingBusy.set(false);
        },
        error: (failure) => {
          this.trainingBusy.set(false);
          this.trainingError.set(toApiError(failure).message);
        },
      });
  }

  applyRatingFilter() {
    if (this.minRating() != null && this.maxRating() != null && this.minRating()! > this.maxRating()!) {
      this.error.set('Minimum rating cannot be greater than maximum rating.');
      return;
    }
    this.loadInsights();
  }

  clearRatingFilter() {
    this.minRating.set(null);
    this.maxRating.set(null);
    this.loadInsights();
  }

  loadPuzzles() {
    if (!this.configured()) return;
    this.puzzleLoading.set(true);
    this.puzzleError.set(null);
    this.api
      .getCoachPuzzles(
        true,
        null,
        this.minRating(),
        this.maxRating(),
        this.selectedDate(),
      )
      .subscribe({
        next: (puzzles) => {
          this.puzzles.set(puzzles);
          this.puzzleLoading.set(false);
        },
        error: (failure) => {
          this.puzzleLoading.set(false);
          this.puzzleError.set(toApiError(failure).message);
        },
      });
  }

  selectPuzzle(puzzle: CoachPuzzle) {
    this.activePuzzle.set(puzzle);
    this.puzzleAttempt.set(null);
    this.clearPuzzleSelection();
  }

  nextPuzzle() {
    this.activePuzzle.set(null);
    this.puzzleAttempt.set(null);
    this.clearPuzzleSelection();
    this.loadPuzzles();
  }

  onPuzzleSquareClick(square: string) {
    const puzzle = this.activePuzzle();
    if (!puzzle || this.puzzleBusy() || this.puzzleAttempt()) return;

    const position = new Chess(puzzle.fen);
    const selected = this.puzzleSelected();
    if (!selected) {
      this.selectPuzzlePiece(square, position);
      return;
    }
    if (selected === square) {
      this.clearPuzzleSelection();
      return;
    }

    const move = position
      .moves({ verbose: true })
      .find((candidate) => candidate.from === selected && candidate.to === square);
    if (move) {
      const uci = `${selected}${square}${move.promotion ?? ''}`;
      this.attemptPuzzle(puzzle.id, uci);
      return;
    }

    this.selectPuzzlePiece(square, position);
  }

  private selectPuzzlePiece(square: string, position: Chess) {
    const piece = position.board().flat().find((cell) => cell?.square === square);
    if (!piece || piece.color !== position.turn()) {
      this.clearPuzzleSelection();
      return;
    }
    this.puzzleSelected.set(square);
    this.puzzleTargets.set(
      position
        .moves({ verbose: true })
        .filter((move) => move.from === square)
        .map((move) => move.to),
    );
  }

  private attemptPuzzle(id: string, uci: string) {
    this.puzzleBusy.set(true);
    this.puzzleError.set(null);
    this.clearPuzzleSelection();
    this.api.attemptCoachPuzzle(id, uci).subscribe({
      next: (attempt) => {
        this.puzzleAttempt.set(attempt);
        this.activePuzzle.set(attempt.puzzle);
        this.puzzles.update((state) =>
          state
            ? {
                ...state,
                puzzles: state.puzzles.map((item) =>
                  item.id === attempt.puzzle.id ? attempt.puzzle : item,
                ),
              }
            : state,
        );
        this.puzzleBusy.set(false);
      },
      error: (failure) => {
        this.puzzleBusy.set(false);
        this.puzzleError.set(toApiError(failure).message);
      },
    });
  }

  private clearPuzzleSelection() {
    this.puzzleSelected.set(null);
    this.puzzleTargets.set([]);
  }

  refresh() {
    this.error.set(null);
    this.api.refreshCoach().subscribe({
      next: (status) => {
        this.refreshStatus.set(status);
        this.startRefreshPolling();
      },
      error: (failure) => this.error.set(toApiError(failure).message),
    });
  }

  private startRefreshPolling() {
    this.clearRefreshTimer();
    this.refreshTimer = setInterval(() => {
      this.api.getCoachRefresh().subscribe({
        next: (status) => {
          this.refreshStatus.set(status);
          if (status.state !== 'RUNNING') {
            this.clearRefreshTimer();
            // Reloading the accounts also reloads the insights once configured.
            this.loadAccounts();
          }
        },
        error: (failure) => {
          this.clearRefreshTimer();
          this.error.set(toApiError(failure).message);
        },
      });
    }, 2500);
  }

  private clearRefreshTimer() {
    if (this.refreshTimer !== null) {
      clearInterval(this.refreshTimer);
      this.refreshTimer = null;
    }
  }

  startPractice() {
    this.practiceBusy.set(true);
    this.practiceError.set(null);
    this.clearSelection();
    this.api.startPracticeGame(this.practiceRating(), this.practiceColor()).subscribe({
      next: (game) => {
        this.practice.set(game);
        this.practiceBusy.set(false);
      },
      error: (failure) => {
        this.practiceBusy.set(false);
        this.practiceError.set(toApiError(failure).message);
      },
    });
  }

  resignPractice() {
    const game = this.practice();
    if (!game) return;
    this.practiceBusy.set(true);
    this.api.resignPracticeGame(game.id).subscribe({
      next: (updated) => {
        this.practice.set(updated);
        this.practiceBusy.set(false);
        this.clearSelection();
      },
      error: (failure) => {
        this.practiceBusy.set(false);
        this.practiceError.set(toApiError(failure).message);
      },
    });
  }

  onSquareClick(square: string) {
    const game = this.practice();
    if (!game || !this.practiceInteractive() || this.practiceBusy()) {
      return;
    }

    const position = new Chess(game.fen);
    const selected = this.selectedSquare();
    const piece = position.board().flat().find((cell) => cell?.square === square);

    if (!selected) {
      this.selectIfOwnPiece(square, piece?.color, position.turn());
      return;
    }

    if (selected === square) {
      this.clearSelection();
      return;
    }

    const played = position
      .moves({ verbose: true })
      .find((move) => move.from === selected && move.to === square);

    if (played) {
      const uci = `${selected}${square}${played.promotion ?? ''}`;
      this.playMove(uci);
      return;
    }

    this.selectIfOwnPiece(square, piece?.color, position.turn());
  }

  private selectIfOwnPiece(square: string, color: string | undefined, turn: string) {
    if (color !== turn) {
      this.clearSelection();
      return;
    }
    const position = new Chess(this.practice()!.fen);
    this.selectedSquare.set(square);
    this.legalTargets.set(
      position
        .moves({ verbose: true })
        .filter((move) => move.from === square)
        .map((move) => move.to),
    );
  }

  private playMove(uci: string) {
    const game = this.practice();
    if (!game) return;
    this.practiceBusy.set(true);
    this.clearSelection();
    this.api.playPracticeMove(game.id, uci).subscribe({
      next: (updated) => {
        this.practice.set(updated);
        this.practiceBusy.set(false);
      },
      error: (failure) => {
        this.practiceBusy.set(false);
        this.practiceError.set(toApiError(failure).message);
      },
    });
  }

  private clearSelection() {
    this.selectedSquare.set(null);
    this.legalTargets.set([]);
  }

  barWidth(count: number, max: number): string {
    if (max <= 0) return '0%';
    return `${Math.max(4, Math.round((count / max) * 100))}%`;
  }

  heatColor(level: number): string {
    if (level <= 0) return 'transparent';
    return `rgba(250, 65, 45, ${0.12 + level * 0.7})`;
  }

  private maxCount(values: number[]): number {
    return values.reduce((max, value) => Math.max(max, value), 0);
  }
}
