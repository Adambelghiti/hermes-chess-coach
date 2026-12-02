import { ComponentFixture, TestBed } from '@angular/core/testing';

import { BoardComponent } from './board';

describe('BoardComponent', () => {
  let component: BoardComponent;
  let fixture: ComponentFixture<BoardComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BoardComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(BoardComponent);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('parses the start position into eight ranks of eight squares', () => {
    const board = component.board();

    expect(board.length).toBe(8);
    expect(board.every((rank) => rank.length === 8)).toBe(true);
    expect(board[0][0]).toBe('r');
    expect(board[0][4]).toBe('k');
    expect(board[7][4]).toBe('K');
    expect(board[4].every((square) => square === null)).toBe(true);
  });

  it('expands empty ranks from the FEN', () => {
    fixture.componentRef.setInput('fen', '8/8/8/8/8/8/8/8 w - - 0 1');
    fixture.detectChanges();

    const squares = component.board().flat();
    expect(squares.length).toBe(64);
    expect(squares.every((square) => square === null)).toBe(true);
  });

  it('maps FEN piece letters to bundled Chessnut SVGs', () => {
    expect(component.pieceSource('q')).toBe('pieces/chessnut/bQ.svg');
    expect(component.pieceSource('K')).toBe('pieces/chessnut/wK.svg');
    expect(component.pieceSource('p')).toBe('pieces/chessnut/bP.svg');
    expect(component.pieceSource(null)).toBeNull();
  });

  it('names the sixty-four squares from a8 to h1', () => {
    const squares = component.squares();

    expect(squares.length).toBe(64);
    expect(squares[0].name).toBe('a8');
    expect(squares[7].name).toBe('h8');
    expect(squares[56].name).toBe('a1');
    expect(squares[63].name).toBe('h1');
    expect(squares[0].light).toBe(true);
    expect(squares[1].light).toBe(false);
  });

  it('flips the board when playing as Black', () => {
    fixture.componentRef.setInput('orientation', 'black');
    fixture.detectChanges();

    const squares = component.squares();

    expect(squares[0].name).toBe('h1');
    expect(squares[63].name).toBe('a8');
  });

  it('marks the from and to squares of the last move', () => {
    fixture.componentRef.setInput('fen', '4k3/8/8/8/8/8/4P3/4K3 w - - 0 1');
    fixture.componentRef.setInput('lastMove', 'e2e4');
    fixture.detectChanges();

    const byName = new Map(component.squares().map((square) => [square.name, square]));

    expect(byName.get('e2')?.isLastMove).toBe(true);
    expect(byName.get('e4')?.isLastMove).toBe(true);
    expect(byName.get('d2')?.isLastMove).toBe(false);
  });

  it('finds the king square when it is in check', () => {
    fixture.componentRef.setInput('fen', '4k3/8/8/8/8/8/4R3/4K3 b - - 0 1');
    fixture.detectChanges();

    expect(component.checkSquare()).toBe('e8');
  });

  it('reports no check square for a quiet position', () => {
    expect(component.checkSquare()).toBeNull();
  });

  it('shows file labels on the bottom rank and rank labels on the left file', () => {
    const squares = component.squares();

    expect(squares[56].fileLabel).toBe('a');
    expect(squares[63].fileLabel).toBe('h');
    expect(squares[0].rankLabel).toBe('8');
    expect(squares[56].rankLabel).toBe('1');
    expect(squares[1].rankLabel).toBeNull();
    expect(squares[1].fileLabel).toBeNull();
  });
});
