import { Component, inject, OnInit, computed } from '@angular/core';
import { ReviewStore } from '../../state/review.store';
import { JsonPipe } from '@angular/common';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-review',
  imports: [JsonPipe, RouterLink],
  templateUrl: './review.html',
  styleUrl: './review.scss'
})
export class ReviewComponent implements OnInit {
  public reviewStore = inject(ReviewStore);

  ngOnInit() {
    // Si on rafraîchit la page, on peut récupérer le jobId depuis l'URL (plus tard)
  }
}