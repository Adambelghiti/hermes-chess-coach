import { Component, computed, input } from '@angular/core';
import { CoachInsights, CoachOpeningReport } from '../../../api/api.types';

@Component({
  selector: 'app-opening-session-report',
  standalone: true,
  templateUrl: './opening-session-report.html',
  styleUrl: './opening-session-report.scss',
})
export class OpeningSessionReportComponent {
  insights = input<CoachInsights | null>(null);

  repertoire = computed<CoachOpeningReport[]>(() => this.insights()?.repertoire ?? []);
  sessions = computed(() => this.insights()?.sessions ?? null);

  worst = computed<CoachOpeningReport | null>(() => {
    const rows = this.repertoire().filter((row) => row.games >= 2);
    return rows.length > 0 ? rows[0] : null;
  });
}
