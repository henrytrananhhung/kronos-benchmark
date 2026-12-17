import { DecimalPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';
import { WorkloadsService } from '../../../../core/services/workloads.service';
import { MessageComponent } from '../../../../shared/components/message/message.component';

/** Section "Official and custom benchmarks" of the Integration Guide. Its numbers come from Java. */
@Component({
  selector: 'kronos-guide-benchmarks',
  imports: [DecimalPipe, MessageComponent, RouterLink],
  templateUrl: './guide-benchmarks.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideBenchmarksComponent {
  protected readonly settings = toSignal(
    inject(WorkloadsService)
      .settings()
      .pipe(catchError(() => of(null))),
  );
}
