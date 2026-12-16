import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/**
 * One value that needs a decision. It shows what was confirmed, what Kronos suggests, or the question. The control for
 * choosing is put inside, and appears only while somebody chooses.
 */
@Component({
  selector: 'kronos-decision-row',
  imports: [MatButtonModule],
  templateUrl: './decision-row.component.html',
  styleUrl: './decision-row.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    role: 'listitem',
    class: 'block',
    '[class.open]': 'decided() === null && waitsFor() === null',
  },
})
export class DecisionRowComponent {
  readonly name = input.required<string>();
  readonly detail = input('');
  /** Field names are shown in a fixed-width font. */
  readonly code = input(false);
  /** What was confirmed, or null. */
  readonly decided = input.required<string | null>();
  readonly decidedNote = input('');
  readonly suggestion = input<string | null>(null);
  readonly reason = input('');
  readonly question = input('');
  readonly problem = input<string | null>(null);
  /** What has to be decided before this, or null. */
  readonly waitsFor = input<string | null>(null);
  readonly used = output();

  /** Ends by itself when something else is decided. */
  protected readonly choosing = linkedSignal({ source: this.decided, computation: () => false });
  protected readonly state = computed(() => {
    if (this.waitsFor() !== null) {
      return 'waiting';
    }
    if (this.choosing()) {
      return 'choosing';
    }
    if (this.decided() !== null) {
      return 'decided';
    }
    return this.suggestion() === null ? 'choosing' : 'suggested';
  });
}
