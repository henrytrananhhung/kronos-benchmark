import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { Origin } from '~/features/application/utils/kronos-values';

/** Where a value comes from. The same colours are used in the whole editor, always with text. */
@Component({
  selector: 'kronos-origin-chip',
  template: '<ng-content />',
  styleUrl: './origin-chip.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.data-origin]': 'origin()' },
})
export class OriginChipComponent {
  readonly origin = input.required<Origin>();
}
