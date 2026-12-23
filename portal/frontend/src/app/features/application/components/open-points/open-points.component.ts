import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { OpenPoint, STEPS } from '~/features/application/utils/setup';

/** What is missing or wrong in the whole setup, each with a link to the place where it is entered. */
@Component({
  selector: 'kronos-open-points',
  imports: [RouterLink],
  templateUrl: './open-points.component.html',
  styleUrl: './open-points.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class OpenPointsComponent {
  private readonly store = inject(ConfigurationStore);

  readonly points = input.required<OpenPoint[]>();
  /** The points of the step on the screen need no link to it. */
  readonly linked = input(true);

  protected readonly rows = computed(() =>
    this.points().map((point) => ({
      ...point,
      stepLabel: STEPS.find(({ id }) => id === point.step)!.label,
      query: { app: this.store.summary()?.id, ...point.link },
    })),
  );
}
