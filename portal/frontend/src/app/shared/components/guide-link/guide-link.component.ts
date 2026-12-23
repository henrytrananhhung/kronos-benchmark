import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { GuideSectionId, guideTitle } from '~/shared/utils/guide-sections';

/** A link to one section of the Integration Guide. Its name always says that it leads there. */
@Component({
  selector: 'kronos-guide-link',
  imports: [RouterLink],
  templateUrl: './guide-link.component.html',
  styleUrl: './guide-link.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideLinkComponent {
  readonly section = input.required<GuideSectionId>();
  protected readonly title = computed(() => guideTitle(this.section()));
}
