import { Component, inject, OnInit } from '@angular/core';
import { ReviewStore } from '../../state/review.store';
import { JsonPipe } from '@angular/common';
import { RouterLink,ActivatedRoute  } from '@angular/router';

@Component({
  selector: 'app-review',
  imports: [JsonPipe, RouterLink],
  templateUrl: './review.html',
  styleUrl: './review.scss'
})
export class ReviewComponent implements OnInit {
  public reviewStore = inject(ReviewStore);
  private route= inject(ActivatedRoute);

  ngOnInit() {
    const id= this.route.snapshot.paramMap.get('id');
    if(id && id!== 'current'){
      this.reviewStore.resumeAnalysis(id);
    }
  }
}