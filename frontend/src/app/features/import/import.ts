import {
  Component,
  signal,
  inject,
  computed,
  WritableSignal,
  OnInit,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Chess } from 'chess.js';
import { ActivatedRoute, Router } from '@angular/router';
import { CoachApiService } from '../../api/coach-api.service';
import { ReviewStore } from '../../state/review.store';
import { PlayerGame, PlayerProfile } from '../../api/api.types';
import { toApiError } from '../../core/http-errors';

interface StatusMessage {
  type: 'success' | 'error' | 'info';
  message: string;
}

interface ArchiveOption {
  url: string;
  year: number;
  month: number;
  label: string;
}

const MONTHS = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
];

function parseArchive(url: string): ArchiveOption | null {
  const match = /\/games\/(\d{4})\/(\d{1,2})\/?$/.exec(url);
  if (!match) return null;

  const year = Number(match[1]);
  const month = Number(match[2]);
  if (year < 2000 || year > 2100 || month < 1 || month > 12) return null;

  return { url, year, month, label: `${MONTHS[month - 1]} ${year}` };
}

@Component({
  selector: 'app-import',
  imports: [FormsModule],
  templateUrl: './import.html',
  styleUrl: './import.scss',
})
export class ImportComponent implements OnInit {
  private router = inject(Router);
  private route = inject(ActivatedRoute);
  private reviewStore = inject(ReviewStore);
  private api = inject(CoachApiService);

  activeTab = signal<'pgn' | 'player'>('pgn');

  pgnInput = signal('');
  pgnStatus = signal<StatusMessage | null>(null);
  depth = signal(12);

  playerSearch = signal('');
  player = signal<PlayerProfile | null>(null);
  archives = signal<ArchiveOption[]>([]);
  selectedArchiveUrl = signal<string | null>(null);
  games = signal<PlayerGame[]>([]);
  playerStatus = signal<StatusMessage | null>(null);
  playerLoading = signal(false);
  gamesLoading = signal(false);

  selectedArchive = computed(
    () => this.archives().find((archive) => archive.url === this.selectedArchiveUrl()) ?? null,
  );

  /** Request generations make late responses from an older search harmless. */
  private playerRequest = 0;
  private archivesRequest = 0;
  private gamesRequest = 0;

  ngOnInit() {
    if (this.route.snapshot.queryParamMap.get('tab') === 'player') {
      this.activeTab.set('player');
    }
  }

  validatePgn() {
    this.analyzePgn(this.pgnInput(), this.pgnStatus);
  }

  searchPlayer() {
    // Invalidate any lookup that is still in flight, even for invalid input.
    const request = ++this.playerRequest;
    this.archivesRequest++;
    this.gamesRequest++;

    const username = this.playerSearch().trim();
    if (!/^[A-Za-z0-9_-]{1,25}$/.test(username)) {
      // The previous lookup is now superseded; do not leave its spinner on.
      this.playerLoading.set(false);
      this.gamesLoading.set(false);
      this.playerStatus.set({
        type: 'error',
        message: 'Enter a Chess.com username (1–25 letters, numbers, _ or -).',
      });
      return;
    }

    this.playerLoading.set(true);
    this.gamesLoading.set(false);
    this.playerStatus.set(null);
    this.player.set(null);
    this.archives.set([]);
    this.selectedArchiveUrl.set(null);
    this.games.set([]);

    this.api.getPlayer(username).subscribe({
      next: (profile) => {
        if (request !== this.playerRequest) return;
        this.player.set(profile);
        this.loadArchives(username, request);
      },
      error: (err) => {
        if (request !== this.playerRequest) return;
        this.playerLoading.set(false);
        this.playerStatus.set({
          type: 'error',
          message: this.describe(err, 'Could not find that player.'),
        });
      },
    });
  }

  onArchiveChange(url: string) {
    const archive = this.archives().find((option) => option.url === url);
    if (archive) {
      this.selectArchive(archive);
    }
  }

  analyzeGame(game: PlayerGame) {
    if (!game.pgn) {
      this.playerStatus.set({
        type: 'error',
        message: 'This game has no PGN to analyse.',
      });
      return;
    }

    this.pgnInput.set(game.pgn);
    this.analyzePgn(game.pgn, this.playerStatus);
  }

  timeClassLabel(timeClass: string | null): string {
    if (!timeClass) return 'Game';
    return timeClass.charAt(0).toUpperCase() + timeClass.slice(1);
  }

  private loadArchives(username: string, playerRequest: number) {
    const request = ++this.archivesRequest;

    this.api.getPlayerArchives(username).subscribe({
      next: (response) => {
        if (
          request !== this.archivesRequest ||
          playerRequest !== this.playerRequest
        ) {
          return;
        }

        const archives = (response.archives ?? [])
          .map(parseArchive)
          .filter((archive): archive is ArchiveOption => archive !== null)
          .sort((a, b) => b.year - a.year || b.month - a.month);

        this.archives.set(archives);
        this.playerLoading.set(false);
        this.gamesLoading.set(false);

        if (archives.length === 0) {
          this.playerStatus.set({
            type: 'info',
            message: 'This player has no public game archives.',
          });
          return;
        }

        this.selectArchive(archives[0]);
      },
      error: (err) => {
        if (
          request !== this.archivesRequest ||
          playerRequest !== this.playerRequest
        ) {
          return;
        }

        this.playerLoading.set(false);
        this.gamesLoading.set(false);
        this.playerStatus.set({
          type: 'error',
          message: this.describe(err, 'Could not load this player’s archives.'),
        });
      },
    });
  }

  private selectArchive(archive: ArchiveOption) {
    const request = ++this.gamesRequest;

    this.selectedArchiveUrl.set(archive.url);
    this.gamesLoading.set(true);
    this.playerStatus.set(null);
    this.games.set([]);

    const username = this.player()?.username ?? this.playerSearch().trim();

    this.api.getPlayerGames(username, archive.year, archive.month).subscribe({
      next: (response) => {
        if (request !== this.gamesRequest) return;

        const games = response.games ?? [];
        this.games.set(games);
        this.gamesLoading.set(false);

        if (games.length === 0) {
          this.playerStatus.set({
            type: 'info',
            message: `No games found in ${archive.label}.`,
          });
        }
      },
      error: (err) => {
        if (request !== this.gamesRequest) return;

        this.gamesLoading.set(false);
        this.playerStatus.set({
          type: 'error',
          message: this.describe(err, 'Could not load games for this month.'),
        });
      },
    });
  }

  private analyzePgn(raw: string, status: WritableSignal<StatusMessage | null>) {
    const rawPgn = raw.trim();

    if (!rawPgn) {
      status.set({ type: 'error', message: 'Please paste a PGN first.' });
      return;
    }
    if (rawPgn.length > 10000) {
      status.set({
        type: 'error',
        message: 'PGN is too long (max 10,000 characters).',
      });
      return;
    }

    try {
      const chess = new Chess();
      chess.loadPgn(rawPgn);

      if (chess.history().length > 512) {
        status.set({
          type: 'error',
          message: 'Game is too long (max 512 moves).',
        });
        return;
      }

      status.set({
        type: 'success',
        message: 'Game accepted. Starting analysis…',
      });

      this.reviewStore.startAnalysis(rawPgn, this.depth()).subscribe({
        next: (job) => this.router.navigate(['/review', job.id]),
        error: (err) => {
          status.set({
            type: 'error',
            message: this.describe(err, 'The server rejected this game.'),
          });
        },
      });
    } catch {
      status.set({ type: 'error', message: 'Invalid PGN format.' });
    }
  }

  private describe(err: unknown, fallback: string): string {
    const info = toApiError(err);
    const suffix =
      info.retryAfterSeconds !== null
        ? ` Try again in ${info.retryAfterSeconds} seconds.`
        : '';
    return `${info.message}${suffix}` || fallback;
  }
}
