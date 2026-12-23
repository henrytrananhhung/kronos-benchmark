import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { MatRadioModule } from '@angular/material/radio';
import { Preset } from '~/shared/models/run.model';
import { CATEGORY_LABELS, PRESETS } from '~/features/benchmark/utils/presets';

/** Chooses the workload. */
@Component({
  selector: 'kronos-preset-choice',
  imports: [MatRadioModule],
  templateUrl: './preset-choice.component.html',
  styleUrl: './preset-choice.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PresetChoiceComponent {
  readonly preset = model.required<Preset>();
  protected readonly presets = PRESETS;
  protected readonly labels = CATEGORY_LABELS;
}
