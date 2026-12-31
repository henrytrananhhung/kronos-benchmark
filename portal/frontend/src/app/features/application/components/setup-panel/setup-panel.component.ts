import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { GuideSectionId } from '~/shared/utils/guide-sections';

/** How far a section is. "info" sections hold help and never count as unfinished. */
export type PanelState = 'done' | 'open' | 'wrong' | 'optional' | 'info';

let next = 0;

/**
 * One group of a step. Closed, it shows a one-line summary, so that people see what they entered without reading
 * every field. Only the page decides which group is open.
 */
@Component({
  selector: 'kronos-setup-panel',
  imports: [GuideLinkComponent],
  templateUrl: './setup-panel.component.html',
  styleUrl: './setup-panel.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '[class.expanded]': 'expanded()',
    '[attr.data-state]': 'state()',
  },
})
export class SetupPanelComponent {
  readonly heading = input.required<string>();
  readonly summary = input('');
  readonly state = input<PanelState>('open');
  /** Short text of the state, such as "3 to do". */
  readonly stateLabel = input('');
  readonly expanded = input(false);
  /** The section of the Integration Guide that explains this group. */
  readonly guide = input<GuideSectionId>();
  readonly toggled = output();

  protected readonly id = `setup-panel-${next++}`;
  protected readonly badge = computed(() => {
    const label = this.stateLabel();
    switch (this.state()) {
      case 'done':
        return label || 'Complete';
      case 'optional':
        return label || 'Optional';
      case 'info':
        return '';
      default:
        return label;
    }
  });
  protected readonly action = computed(() => {
    if (this.expanded()) {
      return 'Close';
    }
    return this.state() === 'info' ? 'Show' : this.state() === 'done' ? 'Edit' : 'Open';
  });
}
