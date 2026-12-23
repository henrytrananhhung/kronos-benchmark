import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** Titles for decisions about a response: which of its fields has the information that Kronos needs. */
export const RESPONSE_COLUMNS: [string, string, string, string] = [
  'Required information',
  'Response field',
  'Example value',
  'Status',
];

/**
 * A table of decisions with four columns: what is decided, two columns that depend on the kind of mapping, and the
 * status. The rows are decision rows, which take the names of the columns from here.
 */
@Component({
  selector: 'kronos-decision-list',
  templateUrl: './decision-list.component.html',
  styleUrl: './decision-list.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DecisionListComponent {
  readonly columns = input.required<[string, string, string, string]>();
  readonly label = input.required<string>();
}
