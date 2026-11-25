import { Component, signal, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Chess } from 'chess.js';

@Component({
  selector: 'app-import',
  imports: [FormsModule],
  templateUrl: './import.html',
  styleUrl: './import.scss',
})
export class ImportComponent {
  activeTab = signal<'pgn' | 'player'>('pgn');
  pgnInput= signal('');
  pgnStatus= signal<{ type: 'success'|'error', message: string} | null>(null);


  validatePgn(){
    const rawPgn = this.pgnInput().trim();

    if(!rawPgn){
      this.pgnStatus.set({ type:'error', message:'Please paste a pgn first.'});
      return;
    }
    
    try{
      const chess= new Chess();
      chess.loadPgn(rawPgn);
      const movesCount= chess.history().length;
      this.pgnStatus.set({ type:'success', message:`Valid Game! Found ${movesCount} moves. Ready for analysis.`});
    }
     catch (error){
      this.pgnStatus.set({type:'error', message:'Invalid PGN format. Please check the text and try again.'});
    }
  }
}
