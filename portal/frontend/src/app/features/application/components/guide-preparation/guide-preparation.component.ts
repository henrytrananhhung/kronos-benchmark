import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Section "Before you begin" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-preparation',
  imports: [RouterLink],
  templateUrl: './guide-preparation.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuidePreparationComponent {}
