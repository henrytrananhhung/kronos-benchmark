import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** A short notice inside a page. Errors are announced by screen readers. */
@Component({
  selector: 'kronos-message',
  templateUrl: './message.component.html',
  styleUrl: './message.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.role]': "kind() === 'error' ? 'alert' : 'status'", '[attr.data-kind]': 'kind()' },
})
export class MessageComponent {
  readonly kind = input<'info' | 'warning' | 'error' | 'success'>('info');
}
