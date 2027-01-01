import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { Check, CheckGroup } from '~/shared/models/result.model';
import { MeasuredPipe } from '~/features/reports/pipes/measured.pipe';
import { SignsInWordsPipe } from '~/features/reports/pipes/signs-in-words.pipe';
import { affectedText, foundText } from '~/features/reports/utils/check-text';

const GROUPS: { group: CheckGroup; title: string }[] = [
  { group: 'RESERVATION', title: 'Reservations' },
  { group: 'FINANCIAL', title: 'Money' },
  { group: 'RECONCILIATION', title: 'Evidence' },
  { group: 'PERFORMANCE', title: 'Load and performance' },
  { group: 'CLEANUP', title: 'Cleanup' },
  { group: 'AUTHENTICATION', title: 'Login' },
];
const EVIDENCE: Record<Check['evidence'], string> = {
  OBSERVED: 'Measured by Kronos',
  PARTICIPANT_REPORTED: 'Reported by the application',
  BOTH: 'Measured and reported',
  NONE: 'None',
};

/** Every rule with what was expected, what was found, and how we know. */
@Component({
  selector: 'kronos-checks-table',
  imports: [MeasuredPipe, SignsInWordsPipe, StatusIndicatorComponent],
  templateUrl: './checks-table.component.html',
  styleUrl: './checks-table.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block overflow-x-auto' },
})
export class ChecksTableComponent {
  readonly checks = input.required<Check[]>();
  /** With a title for each group of checks. Off where the table holds the checks of one requirement. */
  readonly grouped = input(true);

  protected readonly evidence = EVIDENCE;
  protected readonly foundText = foundText;
  protected readonly affectedText = affectedText;
  protected readonly groups = computed(() => {
    const known = new Set<string>(GROUPS.map(({ group }) => group));
    // A group of a newer worker is shown too, with its own name.
    const others = [...new Set(this.checks().map((check) => check.group))]
      .filter((group) => !known.has(group))
      .map((group) => ({ group, title: group }));
    return [...GROUPS, ...others]
      .map(({ group, title }) => ({
        title,
        checks: this.checks().filter((check) => check.group === group),
      }))
      .filter(({ checks }) => checks.length > 0);
  });
}
