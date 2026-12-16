import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { OperationName } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { OPERATIONS } from '../../utils/kronos-values';
import { OpenPointsComponent } from '../open-points/open-points.component';
import { OperationSectionComponent } from '../operation-section/operation-section.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

const SHARES: Record<OperationName, string> = {
  reserve: 'A user reserves one parking space. 70% of the load',
  spaces: 'A user looks at all parking spaces. 20% of the load',
  deposit: 'A user adds money to the account. 10% of the load',
};

/** Step 3: the three APIs that the benchmark calls like a user. */
@Component({
  selector: 'kronos-apis-section',
  imports: [
    MatButtonModule,
    MatCardModule,
    OpenPointsComponent,
    OperationSectionComponent,
    StepBarComponent,
  ],
  templateUrl: './apis-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class ApisSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  /** The API that is open, from the address of the page. */
  readonly api = input<string>();

  protected readonly opened = computed(() => OPERATIONS.find(({ name }) => name === this.api()));
  protected readonly cards = computed(() =>
    OPERATIONS.map(({ name, label }) => {
      const points = this.pointsOf(name);
      const described = this.store.valueAt(['operations', name]) !== undefined;
      const open = points.filter(({ kind }) => kind !== 'hint').length;
      return {
        name,
        label,
        share: SHARES[name],
        described,
        done: described && open === 0,
        state: !described ? 'Not described yet' : open === 0 ? 'Complete' : `${open} to do`,
        address: described
          ? `${this.store.textAt(['operations', name, 'method'])} ${this.store.textAt(['operations', name, 'path'])}`.trim()
          : '',
      };
    }),
  );
  protected readonly points = computed(() => {
    const api = this.opened();
    return api && this.store.valueAt(['operations', api.name]) !== undefined
      ? this.pointsOf(api.name)
      : [];
  });
  protected readonly note = computed(() => {
    const open = this.cards().filter(({ done }) => !done).length;
    return open > 0 ? `${3 - open} of 3 are complete. You can finish later.` : '';
  });

  private pointsOf(name: OperationName) {
    return this.store.openPoints().filter(({ link }) => link.api === name);
  }
}
