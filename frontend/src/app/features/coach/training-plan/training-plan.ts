import { Component, input, output } from '@angular/core';
import { CoachTrainingPlan } from '../../../api/api.types';

@Component({
  selector: 'app-training-plan',
  standalone: true,
  templateUrl: './training-plan.html',
  styleUrl: './training-plan.scss',
})
export class TrainingPlanComponent {
  plan = input<CoachTrainingPlan | null>(null);
  busy = input(false);
  complete = output<string>();
}
