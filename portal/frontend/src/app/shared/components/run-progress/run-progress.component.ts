import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { GuideLinkComponent } from '../guide-link/guide-link.component';
import { MessageComponent } from '../message/message.component';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';
import { Preset, RunProgress, Stage } from '../../models/run.model';

const STAGES: { stage: Stage; label: string; explanation: string }[] = [
  {
    stage: 'VALIDATE',
    label: 'Check',
    explanation: 'Kronos checks the configuration and the address',
  },
  { stage: 'SEED', label: 'Seed', explanation: 'Your application creates test users and spaces' },
  { stage: 'PREPARE', label: 'Prepare', explanation: 'Kronos writes all requests in advance' },
  {
    stage: 'EXECUTE',
    label: 'Load',
    explanation: 'The test users send their requests. Only this is measured',
  },
  { stage: 'AUDIT', label: 'Audit', explanation: 'Your application reports what it has stored' },
  { stage: 'VERIFY', label: 'Verify', explanation: 'Kronos compares answers and stored facts' },
  { stage: 'CLEANUP', label: 'Cleanup', explanation: 'Your application removes the test data' },
  { stage: 'PUBLISH', label: 'Result', explanation: 'The result is written' },
];

const KINDS: Record<Preset, string> = {
  trial: 'Integration trial, not official',
  race: 'Official race',
  sustained: 'Official sustained load',
  full: 'Official full benchmark',
  custom: 'Custom benchmark, never official',
};

/** Where a benchmark is. There are no live numbers, because collecting them would disturb the measurement. */
@Component({
  selector: 'kronos-run-progress',
  imports: [
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
    MatCardModule,
    MatProgressBarModule,
    MessageComponent,
    RouterLink,
    StatusIndicatorComponent,
  ],
  templateUrl: './run-progress.component.html',
  styleUrl: './run-progress.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RunProgressComponent {
  readonly progress = input.required<RunProgress>();
  /** The button after the end. */
  readonly closeLabel = input('New benchmark');
  readonly cancelled = output<void>();
  readonly closed = output<void>();

  protected readonly kind = computed(() => {
    const { preset } = this.progress().run;
    return preset ? KINDS[preset] : '';
  });
  protected readonly active = computed(() =>
    ['QUEUED', 'RUNNING'].includes(this.progress().run.state),
  );
  protected readonly stages = computed(() => {
    const { run, stage } = this.progress();
    const current =
      run.state === 'FINISHED'
        ? STAGES.length
        : run.state === 'RUNNING'
          ? STAGES.findIndex((entry) => entry.stage === stage)
          : -1;
    return STAGES.map((entry, index) => ({
      ...entry,
      state: index < current ? 'done' : index === current ? 'current' : 'open',
    }));
  });
}
