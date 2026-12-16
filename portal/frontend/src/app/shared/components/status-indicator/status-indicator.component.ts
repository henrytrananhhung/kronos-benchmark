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
  INVALID: { symbol: '!', tone: 'serious', label: 'Invalid' },
  NOT_APPLICABLE: { symbol: '–', tone: 'neutral', label: 'Not applicable' },
  NOT_VERIFIED: { symbol: '–', tone: 'neutral', label: 'Not verified' },
  QUEUED: { symbol: '…', tone: 'neutral', label: 'Waiting' },
  RUNNING: { symbol: '▸', tone: 'neutral', label: 'Running' },
  NOT_STARTED: { symbol: '–', tone: 'neutral', label: 'Not started' },
  OUTDATED: { symbol: '↻', tone: 'warning', label: 'Outdated' },
  OK: { symbol: '✓', tone: 'good', label: 'OK' },
  PROBLEM: { symbol: '!', tone: 'serious', label: 'Problem' },
};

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
    () =>
      APPEARANCES[this.status()] ?? { symbol: '–', tone: 'neutral' as Tone, label: this.status() },
  );
}
