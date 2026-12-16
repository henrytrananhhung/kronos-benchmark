import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatCardModule } from '@angular/material/card';

/** Says plainly that a page is not built yet. Removed when the last page is implemented. */
@Component({
  selector: 'kronos-not-available',
  imports: [MatCardModule],
  templateUrl: './not-available.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotAvailableComponent {
  readonly heading = input.required<string>();
  readonly alternative = input.required<string>();
}
