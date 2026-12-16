import { ChangeDetectionStrategy, Component } from '@angular/core';
import { NotAvailableComponent } from '../../../shared/components/not-available/not-available.component';

@Component({
  selector: 'kronos-reports-page',
  imports: [NotAvailableComponent],
  templateUrl: './reports-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportsPageComponent {}
