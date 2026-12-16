import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { MatExpansionModule } from '@angular/material/expansion';

/** The four numbers of a constant load that people mix up. With official numbers, their required values are named. */
@Component({
  selector: 'kronos-load-terms',
  imports: [DecimalPipe, MatExpansionModule],
  templateUrl: './load-terms.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block max-w-5xl' },
})
export class LoadTermsComponent {
  readonly users = input.required<number | null>();
  readonly minimum = input.required<number | null>();
  readonly rate = input.required<number | null>();
}
