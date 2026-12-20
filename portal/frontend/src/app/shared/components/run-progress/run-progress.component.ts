import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { AppIdentityComponent } from '../app-identity/app-identity.component';
import { GuideLinkComponent } from '../guide-link/guide-link.component';
import { MessageComponent } from '../message/message.component';
import { PendingCleanupComponent } from '../pending-cleanup/pending-cleanup.component';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';
import { Preset, RunProgress, Stage } from '../../models/run.model';

/** "2 min 05 s" or "45 s". Whole seconds, never negative. */
export function duration(milliseconds: number): string {
  const seconds = Math.max(0, Math.floor(milliseconds / 1000));
  const minutes = Math.floor(seconds / 60);
  return minutes > 0 ? `${minutes} min ${String(seconds % 60).padStart(2, '0')} s` : `${seconds} s`;
}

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
  {
    stage: 'CLEANUP',
    label: 'Cleanup',
    explanation: 'Between executions only. The last one keeps its test data until you clean it up',
  },
  { stage: 'PUBLISH', label: 'Result', explanation: 'The result is written' },
];

/** The short name of a stage, as the progress shows it. */
export function stageLabel(stage: Stage | null): string {
  return STAGES.find((entry) => entry.stage === stage)?.label ?? 'Waiting';
}

/** What a preset is, in a few words. */
export const KINDS: Record<Preset, string> = {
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
    AppIdentityComponent,
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
    MatCardModule,
    MatProgressBarModule,
    MessageComponent,
    PendingCleanupComponent,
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
  /** The worker was asked to clean up, with the new state. */
  readonly cleanupRequested = output<RunProgress>();

  /** The clock of the browser, for times since or until something the worker wrote. */
  protected readonly now = signal(Date.now());

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), 1000);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
  }

  protected readonly elapsed = computed(() =>
    duration(this.now() - Date.parse(this.progress().run.requestedAt)),
  );
  protected readonly inStage = computed(() => {
    const { updatedAt } = this.progress();
    return updatedAt ? duration(this.now() - Date.parse(updatedAt)) : null;
  });
  /** Only the planned load time of the current execution: nothing else of a run has a known length. */
  protected readonly load = computed(() => {
    const { plannedLoadEndAt, plannedLoadSeconds } = this.progress();
    if (!plannedLoadEndAt || plannedLoadSeconds <= 0) {
      return null;
    }
    const left = Date.parse(plannedLoadEndAt) - this.now();
    const done = plannedLoadSeconds * 1000 - left;
    return {
      percent: Math.min(100, Math.max(0, (done / (plannedLoadSeconds * 1000)) * 100)),
      left: left > 0 ? duration(left) : null,
      planned: duration(plannedLoadSeconds * 1000),
    };
  });
  protected readonly workerSeen = computed(() => {
    const { workerSeenAt } = this.progress();
    return workerSeenAt ? duration(this.now() - Date.parse(workerSeenAt)) : null;
  });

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
    // The final cleanup comes after the result, only when someone asks for it.
    const keptAtEnd = (entry: { stage: Stage }) =>
      entry.stage === 'CLEANUP' && run.state === 'FINISHED' && run.cleanup !== 'CLEAN';
    return STAGES.map((entry, index) => ({
      ...entry,
      state: keptAtEnd(entry)
        ? 'open'
        : index < current
          ? 'done'
          : index === current
            ? 'current'
            : 'open',
    }));
  });
}
