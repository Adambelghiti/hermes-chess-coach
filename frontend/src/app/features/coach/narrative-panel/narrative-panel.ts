import { Component, input, model, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CoachFollowUp, CoachNarrative } from '../../../api/api.types';

/**
 * The conversational-coach panel: the narrative, the trailing-week comparison
 * and the constrained follow-up form. Kept as its own component so the coach
 * stylesheet stays within budget and the panel can be reused.
 */
@Component({
  selector: 'app-narrative-panel',
  standalone: true,
  imports: [FormsModule],
  templateUrl: './narrative-panel.html',
  styleUrl: './narrative-panel.scss',
})
export class NarrativePanelComponent {
  narrative = input<CoachNarrative | null>(null);
  loading = input(false);
  error = input<string | null>(null);
  followUp = input<CoachFollowUp | null>(null);
  followUpLoading = input(false);
  followUpError = input<string | null>(null);
  question = model('');
  refresh = output<void>();
  ask = output<void>();
}
