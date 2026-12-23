import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { ENTRY_STEPS, EntryStep, STEPS, stepState } from '~/features/application/utils/setup';
import { trialStatement } from '~/shared/utils/statements';

/** The five steps with a tick for finished ones and what is left in the others. They can be opened in any order. */
@Component({
  selector: 'kronos-setup-steps',
  imports: [RouterLink],
  templateUrl: './setup-steps.component.html',
  styleUrl: './setup-steps.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SetupStepsComponent {
  private readonly store = inject(ConfigurationStore);

  readonly current = input.required<string>();

  protected readonly query = computed(() => ({ app: this.store.summary()?.id }));
  protected readonly steps = computed(() => {
    const points = this.store.openPoints();
    const known = this.store.preview() !== null || this.store.summary() !== null;
    const trial = trialStatement(this.store.summary()?.lastRuns ?? []);
    return STEPS.map((step, index) => {
      const entry = ENTRY_STEPS.includes(step.id as EntryStep)
        ? stepState(step.id as EntryStep, points, this.store.keyReady())
        : null;
      const state =
        entry && known
          ? entry
          : step.id === 'trial'
            ? { kind: trial.current ? 'done' : 'later', label: trial.label }
            : { kind: 'later', label: '' };
      // Only what needs attention is written. A finished step has its tick.
      const detail =
        state.kind === 'open' ||
        state.kind === 'wrong' ||
        (step.id === 'trial' && trial.run !== null)
          ? state.label
          : '';
      const spoken = state.kind === 'done' && detail === '' ? `, ${state.label}` : '';
      return { ...step, number: index + 1, state, detail, spoken };
    });
  });
}
