import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { StartReadiness } from '~/shared/models/run.model';
import { count } from '~/shared/utils/numbers';
import { blockers, endsByItself, inState } from '~/features/benchmark/utils/readiness';

/**
 * The start, always at the bottom of the window, with the reason beside it when it is not possible. It starts the form
 * with the ID `run-form`.
 */
@Component({
  selector: 'kronos-start-bar',
  imports: [MatButtonModule, StatusIndicatorComponent],
  templateUrl: './start-bar.component.html',
  styleUrl: './start-bar.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StartBarComponent {
  /** What the backend says. Null until it has answered for the chosen application and workload. */
  readonly readiness = input.required<StartReadiness | null>();
  /** Why the backend could not be asked. */
  readonly problem = input<string | null>(null);
  /** Whether the settings are planned, and what is wrong with them otherwise. */
  readonly planned = input(false);
  readonly mistake = input<string | null>(null);
  /** Whether a start is under way. */
  readonly starting = input(false);
  /** Whether something else has to be answered first. */
  readonly waiting = input(false);
  /** Asks for the list of everything that was looked at. */
  readonly explained = output();

  protected readonly ready = computed(() => this.readiness()?.ready === true);
  protected readonly canStart = computed(
    () => this.ready() && this.planned() && !this.starting() && !this.waiting(),
  );
  protected readonly state = computed<{ status: string; label: string; text: string | null }>(
    () => {
      const readiness = this.readiness();
      if (this.starting()) {
        return { status: 'WAITING', label: 'Starting …', text: null };
      }
      if (this.problem() && !readiness) {
        return {
          status: 'PROBLEM',
          label: 'Kronos could not check whether this benchmark can start',
          text: this.problem(),
        };
      }
      if (!readiness || this.waiting()) {
        return {
          status: 'WAITING',
          label: 'Checking whether this benchmark can start …',
          text: null,
        };
      }
      if (!readiness.ready) {
        const open = blockers(readiness);
        return {
          status: open.every(({ state }) => state === 'WAITING') ? 'WAITING' : 'MISSING',
          label: endsByItself(open)
            ? 'Not ready yet'
            : `Not ready: ${count(open.length, 'open point', 'open points')}`,
          text:
            open.length === 1
              ? (open[0].details[0] ?? open[0].title)
              : open.map(({ title }) => title).join(' · '),
        };
      }
      if (this.mistake()) {
        return {
          status: 'PROBLEM',
          label: 'The settings need a correction',
          text: this.mistake(),
        };
      }
      if (!this.planned()) {
        return { status: 'WAITING', label: 'Planning the workload …', text: null };
      }
      const warnings = inState(readiness, 'WARNING');
      return {
        status: 'OK',
        label: 'Ready to start',
        text:
          warnings.length === 0
            ? null
            : `${count(warnings.length, 'warning', 'warnings')}: ${warnings.map(({ title }) => title).join(' · ')}`,
      };
    },
  );
}
