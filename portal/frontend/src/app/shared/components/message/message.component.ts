import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

type Kind = 'info' | 'warning' | 'error' | 'success';

/** Symbols as in kronos-status-indicator, so that a notice never depends on colour alone. */
const SYMBOLS: Record<Kind, string> = { info: 'i', warning: '!', error: '✕', success: '✓' };

/**
 * A notice inside a page. Errors are announced by screen readers. With a heading it becomes a banner, for states that
 * must not be overlooked: a running benchmark, a target that waits, test data that is kept, missing evidence.
 */
@Component({
  selector: 'kronos-message',
  templateUrl: './message.component.html',
  styleUrl: './message.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '[attr.role]': "kind() === 'error' ? 'alert' : 'status'",
    '[attr.data-kind]': 'kind()',
    '[attr.data-banner]': 'heading() ? "" : null',
  },
})
export class MessageComponent {
  readonly kind = input<Kind>('info');
  /** Makes the notice a banner with this title. */
  readonly heading = input<string>();

  protected readonly symbol = computed(() => SYMBOLS[this.kind()]);
}
