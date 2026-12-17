import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { EndpointExamplesComponent } from '../endpoint-examples/endpoint-examples.component';

/** Section "Cleanup" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-cleanup',
  imports: [EndpointExamplesComponent, RouterLink],
  templateUrl: './guide-cleanup.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideCleanupComponent {}
