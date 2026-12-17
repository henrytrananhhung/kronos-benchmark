import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { WorkloadsService } from '../../../../core/services/workloads.service';

/** Section "Integration trial" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-trial',
  templateUrl: './guide-trial.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideTrialComponent {
  protected readonly settings = toSignal(
    inject(WorkloadsService)
      .settings()
      .pipe(catchError(() => of(null))),
  );
}
