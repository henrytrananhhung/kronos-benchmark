import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { RouterLink } from '@angular/router';
import { EndpointInstructionsComponent } from '../components/endpoint-instructions/endpoint-instructions.component';
import { ManagementCall } from '../models/preview.model';

/** The integration guide: what a team adds to its application, with requests and answers to copy. */
@Component({
  selector: 'kronos-guide-page',
  imports: [EndpointInstructionsComponent, MatCardModule, RouterLink],
  templateUrl: './guide-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuidePageComponent {
  protected readonly calls: { call: ManagementCall; title: string }[] = [
    { call: 'seed', title: '1. Seed creates the test data' },
    { call: 'audit', title: '2. Audit reports what is stored' },
    { call: 'cleanup', title: '3. Cleanup removes the test data' },
  ];
}
