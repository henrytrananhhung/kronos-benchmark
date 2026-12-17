import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { GuideLinkComponent } from '../../../../shared/components/guide-link/guide-link.component';
import { OperationName } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { OPERATIONS } from '../../utils/kronos-values';
import { CASES, caseIndex } from '../../utils/response-cases';
import { apiPartOf, apiStates, inWords, StepState } from '../../utils/setup';
import { OperationSectionComponent } from '../operation-section/operation-section.component';
import { StepIntroComponent } from '../step-intro/step-intro.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

const PURPOSES: Record<OperationName, string> = {
  reserve: 'A user reserves one parking space. It is part of every official benchmark.',
  spaces: 'A user looks at all parking spaces. Kronos also reads them before and after each test.',
  deposit: 'A user adds money to the account.',
};

/** Step 3: the three APIs that the benchmark calls like a user. */
@Component({
  selector: 'kronos-apis-section',
  imports: [
    MatButtonModule,
    OperationSectionComponent,
    StepBarComponent,
    StepIntroComponent,
    GuideLinkComponent,
  ],
  templateUrl: './apis-section.component.html',
  styleUrl: './apis-section.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class ApisSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  /** The API that is open, and its section, from the address of the page. */
  readonly api = input<string>();
  readonly part = input<string>();

  protected readonly opened = computed(() => OPERATIONS.find(({ name }) => name === this.api()));
  protected readonly cards = computed(() =>
    OPERATIONS.map(({ name, label }) => {
      const described = this.store.valueAt(['operations', name, 'path']) !== undefined;
      const states = apiStates(this.store.openPoints(), name);
      const request: StepState = described
        ? states.request
        : { kind: 'open', label: 'Not described yet' };
      const missingCases = this.missingCases(name);
      const responses: StepState = !described
        ? { kind: 'open', label: 'Not described yet' }
        : states.responses.kind === 'done' && missingCases > 0
          ? { kind: 'open', label: `${missingCases} to do` }
          : states.responses;
      const extra = name === 'spaces' ? states.board : states.id;
      const done = [request, responses, extra].every(({ kind }) => kind === 'done');
      const problems = this.store
        .openPoints()
        .filter(
          (point) =>
            point.kind !== 'hint' && apiPartOf(point.place, name, point.text) !== null && described,
        )
        .slice(0, 3)
        .map(({ text }) => text);
      return {
        name,
        label,
        purpose: PURPOSES[name],
        described,
        done,
        request,
        responses,
        address: described
          ? `${this.store.textAt(['operations', name, 'method'])} ${inWords(this.store.textAt(['operations', name, 'path']))}`
          : '',
        problems,
      };
    }),
  );
  /** The next API that is not complete, after the open one. */
  private readonly nextApi = computed(() => {
    const cards = this.cards();
    const index = cards.findIndex(({ name }) => name === this.api());
    return [...cards.slice(index + 1), ...cards.slice(0, index)].find(({ done }) => !done) ?? null;
  });
  protected readonly nextLabel = computed(() => {
    const next = this.nextApi();
    return next ? `Continue: ${next.label}` : 'Continue: all three APIs';
  });
  protected readonly note = computed(() => {
    const open = this.cards().filter(({ done }) => !done).length;
    return open > 0 ? `${3 - open} of 3 APIs are complete. You can finish later.` : '';
  });

  protected goNext(): void {
    const next = this.nextApi();
    this.flow.saveAndGo('apis', { api: next?.name });
  }

  private missingCases(name: OperationName): number {
    const rules = this.store.valueAt(['operations', name, 'outcomes']);
    const list = Array.isArray(rules) ? rules : [];
    return CASES[name].filter(
      ({ need, meaning }) => need === 'required' && caseIndex(list, meaning) < 0,
    ).length;
  }
}
