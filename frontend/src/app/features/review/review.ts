import { Component, inject, OnInit, signal } from '@angular/core';
import { ReviewStore } from '../../state/review.store';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { BoardComponent } from '../../shared/board/board';
import { JsonPipe, DecimalPipe } from '@angular/common';
import { EvalChartComponent } from '../../shared/eval-chart/eval-chart';

@Component({
  selector: 'app-review',
  standalone: true,
  imports: [BoardComponent, RouterLink, DecimalPipe, JsonPipe,EvalChartComponent], 
  templateUrl: './review.html',
  styleUrl: './review.scss'
})
export class ReviewComponent implements OnInit {
  public reviewStore = inject(ReviewStore);
  private route = inject(ActivatedRoute);
  
  // Signal pour naviguer dans les coups (0 = position initiale)
  public currentPly = signal(0);

  ngOnInit() {
    const id = this.route.snapshot.paramMap.get('id');
    if (id && id !== 'current') {
      // Si on rafraîchit la page, on reprend le job
      this.reviewStore.resumeAnalysis(id);
    }
  }
}