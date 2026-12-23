import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { RouterLink } from '@angular/router';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatementsComponent } from '~/shared/components/statements/statements.component';
import {
  officialSummary,
  previewStatement,
  setupStatement,
  Statement,
  trialSummary,
} from '~/shared/utils/statements';
import { OPERATIONS } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SetupFlow } from '~/features/application/services/setup-flow.service';
import { ENTRY_STEPS, StepId, STEPS, stepState, withKey } from '~/features/application/utils/setup';
import { DataFlowComponent } from '../data-flow/data-flow.component';
import { OpenPointsComponent } from '../open-points/open-points.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { StepIntroComponent } from '../step-intro/step-intro.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

/** Step 4: everything at a glance. What is open, the way of the data, and all requests. */
@Component({
  selector: 'kronos-review-section',
  imports: [
    DataFlowComponent,
    MatCardModule,
    MatExpansionModule,
    MessageComponent,
    OpenPointsComponent,
    RequestPreviewComponent,
    RouterLink,
    StatementsComponent,
    StepBarComponent,
    StepIntroComponent,
  ],
  templateUrl: './review-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class ReviewSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  protected readonly points = computed(() =>
    withKey(this.store.openPoints(), this.store.keyReady()),
  );
  /** Without recommendations, which do not prevent a benchmark. */
  protected readonly open = computed(
    () => this.points().filter(({ kind }) => kind !== 'hint').length,
  );
  protected readonly requests = computed(() => {
    const preview = this.store.preview();
    const illustrative = this.store.illustrative();
    return [
      {
        title: 'Seed',
        request: preview?.management.seed,
        illustrative: false,
        place: this.place('test-data'),
      },
      ...OPERATIONS.map(({ name, label }) => ({
        title: label,
        request: preview?.operations[name],
        illustrative,
        place: this.place('apis', { api: name, part: 'request' }),
      })),
      {
        title: 'Audit',
        request: preview?.management.audit,
        illustrative: false,
        place: this.place('connection'),
      },
      {
        title: 'Cleanup',
        request: preview?.management.cleanup,
        illustrative: false,
        place: this.place('connection'),
      },
    ];
  });
  protected readonly built = computed(
    () => this.requests().filter(({ request }) => request && !request.problem).length,
  );
  /** Setup, request previews, integration trial and official benchmark. Never one combined state. */
  protected readonly statements = computed<Statement[]>(() => {
    const points = this.points().filter(({ kind }) => kind !== 'hint');
    const runs = this.store.summary()?.lastRuns ?? [];
    const keyReady = this.store.keyReady();
    const open = ENTRY_STEPS.find(
      (step) => stepState(step, this.store.openPoints(), keyReady).kind !== 'done',
    );
    const business = OPERATIONS.map(({ name }) => this.store.preview()?.operations[name]);
    return [
      {
        ...setupStatement(
          points.filter(({ kind }) => kind === 'missing').length,
          points.filter(({ kind }) => kind === 'wrong').length,
        ),
        action: open ? this.action(open) : null,
      },
      {
        ...previewStatement(
          this.built(),
          this.requests().length,
          this.store.illustrative() && business.some((request) => request && !request.problem),
        ),
        action: null,
      },
      { ...trialSummary(runs), action: this.action('trial') },
      {
        ...officialSummary(runs),
        action: {
          label: 'Open “Run Benchmark”',
          route: ['/run'],
          query: { application: this.store.summary()?.id },
        },
      },
    ];
  });

  private action(step: StepId): Statement['action'] {
    return {
      label: `Open “${STEPS.find(({ id }) => id === step)!.label}”`,
      route: ['/my-app/setup', step],
      query: { app: this.store.summary()?.id },
    };
  }

  private place(step: StepId, query: Record<string, string> = {}) {
    return {
      label: `Open “${STEPS.find(({ id }) => id === step)!.label}”`,
      route: ['/my-app/setup', step],
      query: { app: this.store.summary()?.id, ...query },
    };
  }
}
