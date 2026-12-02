import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { SessionStore } from '../../state/session.store';
import { RecentAnalysesStore } from '../../state/recent-analyses.store';
import { BoardComponent } from '../../shared/board/board';

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, BoardComponent, DatePipe],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class DashboardComponent {
  public session = inject(SessionStore);
  public recent = inject(RecentAnalysesStore);

  clearRecent() {
    this.recent.clear();
  }
}
