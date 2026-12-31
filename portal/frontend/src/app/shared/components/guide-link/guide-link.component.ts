import {
  booleanAttribute,
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
} from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';
import { GuideSectionId, guideTitle } from '~/shared/utils/guide-sections';

/**
 * A link to one section of the Integration Guide. Its name always says that it leads there. It opens a new tab, so that
 * the page stays as it is, also what has no place in a store: a pasted text, a filter, an open dialog.
 */
@Component({
  selector: 'kronos-guide-link',
  imports: [MatTooltipModule],
  templateUrl: './guide-link.component.html',
  styleUrl: './guide-link.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideLinkComponent {
  readonly section = input.required<GuideSectionId>();
  /** Only a question mark, for the heading of the part that the section explains. */
  readonly compact = input(false, { transform: booleanAttribute });

  protected readonly title = computed(() => guideTitle(this.section()));
  protected readonly address = computed(() => `/my-app/guide/${this.section()}`);
  protected readonly description = computed(
    () => `Integration Guide: ${this.title()} (opens in a new tab)`,
  );
}
