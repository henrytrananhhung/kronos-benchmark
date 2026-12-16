import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { DecisionListComponent } from '../decision-list/decision-list.component';

/**
 * One value that needs a decision. It shows what was confirmed, what Kronos suggests, or the question. The control for
 * choosing is put inside, and appears only while somebody chooses. Only open questions are highlighted.
 */
@Component({
  selector: 'kronos-decision-row',
  imports: [MatButtonModule, NgTemplateOutlet],
  templateUrl: './decision-row.component.html',
  styleUrl: './decision-row.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    role: 'listitem',
    class: 'block',
    '[class.open]': "state() === 'choosing' && decided() === null",
  },
})
export class DecisionRowComponent {
  private readonly list = inject(DecisionListComponent, { optional: true });

  readonly name = input.required<string>();
  readonly detail = input('');
  /** Field names are shown in a fixed-width font. */
  readonly code = input(false);
  /** A value for the second or third column: the pasted value of a request, or the example of a response. */
  readonly sample = input('');
  /** Before the decision for a request (what was pasted), after it for a response (what the field holds). */
  readonly samplePosition = input<'before' | 'after'>('before');
  /** What was confirmed, or null. */
  readonly decided = input.required<string | null>();
  readonly decidedNote = input('');
  readonly suggestion = input<string | null>(null);
  readonly reason = input('');
  readonly question = input('');
  readonly problem = input<string | null>(null);
  /** What has to be decided before this, or null. */
  readonly waitsFor = input<string | null>(null);
  /** Names of the columns, for a row that is drawn from a template outside its list. */
  readonly columns = input<[string, string, string, string] | null>(null);
  readonly used = output();

  /** Ends by itself when something else is decided. */
  protected readonly choosing = linkedSignal({ source: this.decided, computation: () => false });
  protected readonly why = signal(false);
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
  protected readonly sampleFirst = computed(() => this.samplePosition() === 'before');
  /** Names of the columns, shown above each value on small screens. */
  protected readonly labels = computed(() => {
    const columns = this.columns() ?? this.list?.columns() ?? ['', '', '', ''];
    return this.sampleFirst()
      ? { sample: columns[1], value: columns[2] }
      : { sample: columns[2], value: columns[1] };
  });
}
