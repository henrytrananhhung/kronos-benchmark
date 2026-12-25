import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { catchError, of, take, takeWhile } from 'rxjs';
import { SessionService } from '~/core/services/session.service';
import { MessageComponent } from '~/shared/components/message/message.component';
import { ProblemComponent } from '~/shared/components/problem/problem.component';
import { poll } from '~/shared/utils/polling';
import { PortalCall } from '~/shared/utils/portal-call';
import { StopAnswer } from '../models/admin.model';
import { AdminService } from '../services/admin.service';

const POLL_MILLIS = 3_000;
/** About 3 minutes. A stop takes less than one, and a stop that fails brings Kronos back within two. */
const MOST_POLLS = 60;

/** Where an administrator confirms that Kronos and its VM go off (decision 112). The VM decides whether they may. */
@Component({
  selector: 'kronos-stop-page',
  imports: [MatButtonModule, MessageComponent, ProblemComponent],
  templateUrl: './stop-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StopPageComponent {
  private readonly admin = inject(AdminService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly session = inject(SessionService).current();
  protected readonly call = new PortalCall();
  protected readonly answer = signal<StopAnswer | null>(null);
  /** Whether the VM has agreed once. If Kronos runs after that, it was started again. */
  protected readonly begun = signal(false);
  protected readonly away = signal(false);

  protected stop(): void {
    this.answer.set(null);
    this.begun.set(false);
    this.away.set(false);
    this.call.send(this.admin.stop(), (answer) => {
      this.answer.set(answer);
      if (answer.stopping) {
        this.begun.set(true);
        this.follow();
      }
    });
  }

  /** No answer is what should happen now. An answer that Kronos does not stop means that it was started again. */
  private follow(): void {
    const ask = () => this.admin.stopAnswer().pipe(catchError(() => of(null)));
    poll(POLL_MILLIS, ask, { first: POLL_MILLIS })
      .pipe(
        take(MOST_POLLS),
        takeWhile((answer) => answer?.stopping !== false, true),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((answer) => {
        this.away.set(answer === null);
        if (answer) {
          this.answer.set(answer);
        }
      });
  }
}
