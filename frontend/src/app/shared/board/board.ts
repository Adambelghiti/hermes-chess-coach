import { Component, input, computed } from '@angular/core';

@Component({
  selector: 'app-board',
  standalone: true,
  templateUrl: './board.html',
  styleUrl: './board.scss'
})
export class BoardComponent {
  // La nouvelle façon Angular de déclarer un Input
  fen = input<string>('rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1');

  // Transformation du FEN en tableau 8x8
  board = computed(() => {
    const positionPart = this.fen().split(' ')[0];
    const rows = positionPart.split('/');
    const result: (string | null)[][] = [];

    for (const row of rows) {
      const boardRow: (string | null)[] = [];
      for (const char of row) {
        if (isNaN(parseInt(char))) {
          boardRow.push(char); // C'est une pièce
        } else {
          for (let i = 0; i < parseInt(char); i++) {
            boardRow.push(null); // Cases vides
          }
        }
      }
      result.push(boardRow);
    }
    return result;
  });

  getPieceSymbol(piece: string): string {
    const symbols: Record<string, string> = {
      'p': '♟', 'r': '♜', 'n': '♞', 'b': '♝', 'q': '♛', 'k': '♚',
      'P': '♙', 'R': '♖', 'N': '♘', 'B': '♗', 'Q': '♕', 'K': '♔'
    };
    return symbols[piece] || '';
  }
}