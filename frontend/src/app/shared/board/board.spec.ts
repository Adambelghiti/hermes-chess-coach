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

  it('maps FEN piece letters to chess symbols', () => {
    expect(component.getPieceSymbol('q')).toBe('♛');
    expect(component.getPieceSymbol('K')).toBe('♔');
    expect(component.getPieceSymbol('')).toBe('');
  });
});
