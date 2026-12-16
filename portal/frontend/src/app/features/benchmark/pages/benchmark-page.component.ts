import { ChangeDetectionStrategy, Component } from '@angular/core';
import { NotAvailableComponent } from '../../../shared/components/not-available/not-available.component';

@Component({
  selector: 'kronos-benchmark-page',
  imports: [NotAvailableComponent],
  templateUrl: './benchmark-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BenchmarkPageComponent {}
