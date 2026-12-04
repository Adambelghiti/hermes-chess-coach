import { Component, input, computed, output } from '@angular/core';
import { Chess } from 'chess.js';

export interface BoardSquare {
  name: string;
  piece: string | null;
  light: boolean;
  isLastMove: boolean;
  isCheck: boolean;
  moveClass: string | null;
  fileLabel: string | null;
  rankLabel: string | null;
}

const FILES = 'abcdefgh';

/**
 * Stateless board renderer. Pieces are the bundled Chessnut set (Apache 2.0,
 * see public/pieces/chessnut/NOTICE.txt), which keeps the board crisp and
 * independent of the platform's Unicode font.
 */
@Component({
  selector: 'app-board',
  standalone: true,
  templateUrl: './board.html',
  styleUrl: './board.scss'
})
export class BoardComponent {
  fen = input<string>('rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1');
  /** UCI of the move that led to this position, used for the last-move highlight. */
  lastMove = input<string | null>(null);
  /** Classification of that move, used to tint its from/to squares. */
  lastMoveClass = input<string | null>(null);
  orientation = input<'white' | 'black'>('white');

  /** Practice mode: accept clicks and show the selected square / legal targets. */
  interactive = input(false);
  selectedSquare = input<string | null>(null);
  legalTargets = input<string[]>([]);
  squareClick = output<string>();

  board = computed(() => {
    const positionPart = this.fen().split(' ')[0];
    const rows = positionPart.split('/');
    const result: (string | null)[][] = [];

    for (const row of rows) {
      const boardRow: (string | null)[] = [];
      for (const char of row) {
        const empty = parseInt(char, 10);
        if (Number.isNaN(empty)) {
          boardRow.push(char);
        } else {
          for (let i = 0; i < empty; i++) {
            boardRow.push(null);
          }
        }
      }
      result.push(boardRow);
    }
    return result;
  });

  /** Square of the side-to-move king when that side is in check. */
  checkSquare = computed<string | null>(() => {
    try {
      const game = new Chess(this.fen());
      if (!game.isCheck()) return null;

      const turn = game.turn();
      for (const row of game.board()) {
        for (const cell of row) {
          if (cell && cell.type === 'k' && cell.color === turn) {
            return cell.square;
          }
        }
      }
      return null;
    } catch {
      return null;
    }
  });

  squares = computed<BoardSquare[]>(() => {
    const grid = this.board();
    const flipped = this.orientation() === 'black';
    const last = this.lastMove();
    const from = last?.slice(0, 2) ?? null;
    const to = last?.slice(2, 4) ?? null;
    const classification = this.lastMoveClass();
    const check = this.checkSquare();
    const result: BoardSquare[] = [];

    for (let displayRow = 0; displayRow < 8; displayRow++) {
      for (let displayCol = 0; displayCol < 8; displayCol++) {
        const row = flipped ? 7 - displayRow : displayRow;
        const col = flipped ? 7 - displayCol : displayCol;
        const name = `${FILES[col]}${8 - row}`;

        result.push({
          name,
          piece: grid[row]?.[col] ?? null,
          light: (row + col) % 2 === 0,
          isLastMove: name === from || name === to,
          isCheck: name === check,
          moveClass: (name === from || name === to) ? classification : null,
          fileLabel: displayRow === 7 ? FILES[col] : null,
          rankLabel: displayCol === 0 ? String(8 - row) : null,
        });
      }
    }
    return result;
  });

  pieceSource(piece: string | null): string | null {
    if (!piece) return null;
    const color = piece === piece.toUpperCase() ? 'w' : 'b';
    return `pieces/chessnut/${color}${piece.toUpperCase()}.svg`;
  }

  pieceAlt(piece: string | null): string {
    if (!piece) return '';
    const names: Record<string, string> = {
      p: 'pawn',
      r: 'rook',
      n: 'knight',
      b: 'bishop',
      q: 'queen',
      k: 'king',
    };
    const color = piece === piece.toUpperCase() ? 'White' : 'Black';
    return `${color} ${names[piece.toLowerCase()] ?? 'piece'}`;
  }
}
