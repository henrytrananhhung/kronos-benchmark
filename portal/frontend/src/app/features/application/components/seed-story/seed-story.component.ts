import { ChangeDetectionStrategy, Component } from '@angular/core';

/** The way of two values from the Seed response to a business request, in three small messages. */
@Component({
  selector: 'kronos-seed-story',
  templateUrl: './seed-story.component.html',
  styleUrl: './seed-story.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SeedStoryComponent {}
