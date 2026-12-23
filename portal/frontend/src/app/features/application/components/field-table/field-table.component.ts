import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FieldDescription } from '~/features/application/models/field-description.model';

/** The fields of a message: name, type, whether it is needed, and what it means. */
@Component({
  selector: 'kronos-field-table',
  templateUrl: './field-table.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block overflow-x-auto' },
})
export class FieldTableComponent {
  readonly label = input.required<string>();
  readonly fields = input.required<FieldDescription[]>();
}
