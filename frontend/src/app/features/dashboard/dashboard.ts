import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { SessionStore } from '../../state/session.store';
import { RecentAnalysesStore } from '../../state/recent-analyses.store';
import { BoardComponent } from '../../shared/board/board';
import { RadarChartComponent } from '../../shared/radar-chart/radar-chart';
import { CoachApiService } from '../../api/coach-api.service';
import { CoachInsights } from '../../api/api.types';

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, BoardComponent, DatePipe, RadarChartComponent],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class DashboardComponent implements OnInit {
  public session = inject(SessionStore);
  public recent = inject(RecentAnalysesStore);
  private coachApi = inject(CoachApiService);

  coach = signal<CoachInsights | null>(null);
  coachLoading = signal(false);

  daily = computed(() => this.coach()?.daily ?? null);
  radar = computed(() => this.coach()?.radar ?? []);

  focus = computed(() => {
    const ranked = this.radar()
      .filter((metric) => metric.value > 0)
      .sort((left, right) => right.value - left.value);
    return ranked.length === 0 ? null : ranked[0];
  });

  ngOnInit() {
    this.loadCoach();
  }

  clearRecent() {
    this.recent.clear();
  }

  private loadCoach() {
    this.coachLoading.set(true);
    this.coachApi.getCoachInsights().subscribe({
      next: (insights) => {
        this.coach.set(insights);
        this.coachLoading.set(false);
      },
      error: () => {
        // The dashboard must stay useful when the coach is not configured.
        this.coach.set(null);
        this.coachLoading.set(false);
      },
    });
  }
}
