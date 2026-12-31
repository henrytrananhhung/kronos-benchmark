import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

type Tone = 'good' | 'warning' | 'serious' | 'critical' | 'neutral';

interface Appearance {
  symbol: string;
  tone: Tone;
  label: string;
}

const APPEARANCES: Record<string, Appearance> = {
  PASS: { symbol: '✓', tone: 'good', label: 'Pass' },
  FAIL: { symbol: '✕', tone: 'critical', label: 'Fail' },
  INCOMPLETE: { symbol: '?', tone: 'warning', label: 'Incomplete' },
  INVALID: { symbol: '!', tone: 'serious', label: 'Needs review' },
  NOT_APPLICABLE: { symbol: '–', tone: 'neutral', label: 'Not applicable' },
  NOT_VERIFIED: { symbol: '–', tone: 'neutral', label: 'Not verified' },
  REPORTED: { symbol: 'i', tone: 'neutral', label: 'Reported, not judged' },
  QUEUED: { symbol: '…', tone: 'neutral', label: 'Waiting' },
  RUNNING: { symbol: '▸', tone: 'neutral', label: 'Running' },
  NOT_STARTED: { symbol: '–', tone: 'neutral', label: 'Not started' },
  FINISHED: { symbol: '■', tone: 'neutral', label: 'Finished' },
  OUTDATED: { symbol: '↻', tone: 'warning', label: 'Outdated' },
  OK: { symbol: '✓', tone: 'good', label: 'OK' },
  KEPT: { symbol: '■', tone: 'warning', label: 'Test data kept' },
  CLEANING: { symbol: '…', tone: 'neutral', label: 'Cleaning up' },
  FAILED: { symbol: '!', tone: 'serious', label: 'Cleanup failed' },
  LEFTOVER: { symbol: '!', tone: 'warning', label: 'Test data left over' },
  CLEAN: { symbol: '✓', tone: 'good', label: 'Test data removed' },
  WAITING: { symbol: '…', tone: 'neutral', label: 'Waiting' },
  DISCONNECTED: { symbol: '!', tone: 'serious', label: 'Worker not responding' },
  PROBLEM: { symbol: '!', tone: 'serious', label: 'Problem' },
  MISSING: { symbol: '✕', tone: 'critical', label: 'Missing' },
  WARNING: { symbol: '!', tone: 'warning', label: 'Warning' },
  OPTIONAL: { symbol: '–', tone: 'neutral', label: 'Optional' },
};

/** The usual text of a state. */
export function statusLabel(status: string): string {
  return APPEARANCES[status]?.label ?? status;
}

/** A state as symbol and text, so that it never depends on colour alone. */
@Component({
  selector: 'kronos-status-indicator',
  templateUrl: './status-indicator.component.html',
  styleUrl: './status-indicator.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatusIndicatorComponent {
  readonly status = input.required<string>();
  /** Replaces the usual text. */
  readonly label = input<string>();

  protected readonly appearance = computed(
    () => APPEARANCES[this.status()] ?? { symbol: '–', tone: 'neutral', label: this.status() },
  );
}
