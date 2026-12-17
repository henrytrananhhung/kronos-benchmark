import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { EndpointExamplesComponent } from '../endpoint-examples/endpoint-examples.component';

/** Section "Seed" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-seed',
  imports: [EndpointExamplesComponent, RouterLink],
  templateUrl: './guide-seed.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideSeedComponent {
  /** The calls for the 1,000 users of the race. */
  protected readonly pages = [
    { offset: 0, users: 'Users 1 to 250' },
    { offset: 250, users: 'Users 251 to 500' },
    { offset: 500, users: 'Users 501 to 750' },
    { offset: 750, users: 'Users 751 to 1000' },
  ];
}
