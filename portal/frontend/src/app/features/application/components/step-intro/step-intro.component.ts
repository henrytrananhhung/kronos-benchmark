import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { GuideLinkComponent } from '../../../../shared/components/guide-link/guide-link.component';
import { GuideSectionId } from '../../../../shared/utils/guide-sections';

/**
 * The top of every step, always in the same order: what the step is for, what people need, what their application has
 * to do, when the step is finished, and where the Integration Guide explains it.
 */
@Component({
  selector: 'kronos-step-intro',
  imports: [GuideLinkComponent],
  templateUrl: './step-intro.component.html',
  styleUrl: './step-intro.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StepIntroComponent {
  readonly heading = input.required<string>();
  readonly need = input.required<string>();
  readonly application = input.required<string>();
  readonly done = input.required<string>();
  readonly guide = input.required<GuideSectionId[]>();
}
