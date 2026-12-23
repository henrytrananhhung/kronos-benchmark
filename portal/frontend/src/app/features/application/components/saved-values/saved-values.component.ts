import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** A field of a described request, and what Kronos puts into it. */
export interface SavedValue {
  key: string;
  name: string;
  /** Where the field is, when that is not the body. */
  where?: string;
  label: string;
  example: string;
}

/** The fields of a described request with the values that Kronos fills in. */
@Component({
  selector: 'kronos-saved-values',
  templateUrl: './saved-values.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class SavedValuesComponent {
  /** For screen readers. */
  readonly caption = input.required<string>();
  readonly values = input.required<SavedValue[]>();
}
