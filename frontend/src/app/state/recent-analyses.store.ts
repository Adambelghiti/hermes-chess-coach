import { Injectable, signal } from '@angular/core';

export interface RecentAnalysis {
  id: string;
  pgnPreview: string;
  submittedAt: number;
}

const STORAGE_KEY = 'hermes_recent_analyses';
const MAX_ITEMS = 8;

/**
 * Remembers the last submitted jobs locally so the dashboard can offer a
 * shortcut back to them. Jobs live in backend memory, so an entry can become
 * stale after a restart; the review screen already reports that case.
 */
@Injectable({ providedIn: 'root' })
export class RecentAnalysesStore {
  readonly items = signal<RecentAnalysis[]>(this.load());

  add(entry: { id: string; pgn: string; submittedAt?: number }): void {
    const preview = entry.pgn.replace(/\s+/g, ' ').trim().slice(0, 90);
    const next = [
      {
        id: entry.id,
        pgnPreview: preview,
        submittedAt: entry.submittedAt ?? Date.now(),
      },
      ...this.items().filter((item) => item.id !== entry.id),
    ].slice(0, MAX_ITEMS);

    this.items.set(next);
    this.persist(next);
  }

  clear(): void {
    this.items.set([]);
    this.persist([]);
  }

  private load(): RecentAnalysis[] {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return [];

      const parsed: unknown = JSON.parse(raw);
      if (!Array.isArray(parsed)) return [];

      return parsed.filter(
        (item): item is RecentAnalysis =>
          !!item &&
          typeof item === 'object' &&
          typeof (item as RecentAnalysis).id === 'string',
      );
    } catch {
      return [];
    }
  }

  private persist(items: RecentAnalysis[]): void {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(items));
    } catch {
      // Storage can be unavailable (private mode, quota); the in-memory
      // signal still works for this session.
    }
  }
}
