import { ChangeDetectionStrategy, Component, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { SetupFlow } from '../../services/setup-flow.service';

/** The way back and the one main action of a step. */
@Component({
  selector: 'kronos-step-bar',
  imports: [MatButtonModule],
  templateUrl: './step-bar.component.html',
  styleUrl: './step-bar.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StepBarComponent {
  protected readonly flow = inject(SetupFlow);

  /** Text of the main action, or null when the step has its main action elsewhere. */
  readonly label = input<string | null>('Save and continue');
  readonly disabled = input(false);
  readonly note = input('');
  readonly backShown = input(true);
  readonly back = output();
  readonly next = output();
}
