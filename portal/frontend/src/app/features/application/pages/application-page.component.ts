import { ChangeDetectionStrategy, Component } from '@angular/core';
import { NotAvailableComponent } from '../../../shared/components/not-available/not-available.component';

@Component({
  selector: 'kronos-application-page',
  imports: [NotAvailableComponent],
  templateUrl: './application-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ApplicationPageComponent {}
