import { Component, signal, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Chess } from 'chess.js';
import { ReviewStore } from '../../state/review.store';
import { Router } from '@angular/router';

@Component({
  selector: 'app-import',
  imports: [FormsModule],
  templateUrl: './import.html',
  styleUrl: './import.scss',
})
export class ImportComponent {
  private router= inject(Router);
  private reviewStore= inject(ReviewStore);

  activeTab = signal<'pgn' | 'player'>('pgn');
  pgnInput= signal('');
  pgnStatus= signal<{ type: 'success'|'error', message: string} | null>(null);
  depth = signal(12);

  validatePgn(){
    const rawPgn = this.pgnInput().trim();

    if(!rawPgn){
      this.pgnStatus.set({ type:'error', message:'Please paste a pgn first.'});
      return;
    }
    if(rawPgn.length > 10000){
      this.pgnStatus.set({type: 'error', message:'PGN is too long (max 10,000 characters).'})
      return;
    }
    
    try{
      const chess= new Chess();
      chess.loadPgn(rawPgn);

      if(chess.history().length > 512 ){
        this.pgnStatus.set({ type:'error', message:'Game is too long (max 512 moves).'})
        return;
      }

      this.pgnStatus.set({ type: 'success', message: 'Game accepted. Starting analysis...' });

      this.reviewStore.startAnalysis(rawPgn, this.depth()).subscribe({
        next: (job) => this.router.navigate(['/review', job.id]),
        error: () => this.pgnStatus.set({
          type: 'error',
          message: 'The server rejected this game. Check the PGN and try again.',
        }),
      });
    }
     catch (error){
      this.pgnStatus.set({type:'error', message:'Invalid PGN format.'});
    }
  }
}
