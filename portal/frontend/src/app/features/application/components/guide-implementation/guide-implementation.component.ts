import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Section "What your application needs" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-implementation',
  imports: [RouterLink],
  templateUrl: './guide-implementation.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideImplementationComponent {}
