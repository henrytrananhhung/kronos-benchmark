import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SetupFlow } from '~/features/application/services/setup-flow.service';

/** Back, Save draft and Continue, always in the same place at the bottom of the window. */
@Component({
  selector: 'kronos-step-bar',
  imports: [MatButtonModule],
  templateUrl: './step-bar.component.html',
  styleUrl: './step-bar.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { role: 'group', 'aria-label': 'Actions of this step' },
})
export class StepBarComponent {
  protected readonly flow = inject(SetupFlow);
  protected readonly store = inject(ConfigurationStore);

  /** Text of the main action, or null when the step has its main action elsewhere. */
  readonly label = input<string | null>('Continue');
  readonly disabled = input(false);
  readonly note = input('');
  readonly backShown = input(true);
  readonly back = output();
  readonly next = output();

  /** A problem of saving in a few words. A list of reasons is shown at the top of the page. */
  protected readonly problem = computed(() => {
    const error = this.flow.error();
    if (!error) {
      return null;
    }
    return error.issues.length > 0
      ? 'Not saved. The reasons are listed at the top of the page.'
      : error.message;
  });

  protected saveDraft(): void {
    this.flow.save().subscribe();
  }
}
