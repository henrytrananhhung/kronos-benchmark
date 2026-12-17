import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { ApplicationsService } from '../../../core/services/applications.service';
import { CopyBlockComponent } from '../copy-block/copy-block.component';

/**
 * How to start the application behind a demo. Shows nothing for every other application. The portal never calls an
 * application, so it cannot say whether this one runs already.
 */
@Component({
  selector: 'kronos-demo-start',
  imports: [CopyBlockComponent],
  templateUrl: './demo-start.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DemoStartComponent {
  readonly applicationId = input<string | null>();

  private readonly demo = toSignal(
    inject(ApplicationsService)
      .demo()
      .pipe(catchError(() => of(null))),
  );
  protected readonly command = computed(() => {
    const demo = this.demo();
    return demo?.available
      ? (demo.modes.find(({ id }) => id === this.applicationId())?.startCommand ?? null)
      : null;
  });
}
