import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';

/** Section "Rules for all three" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-management',
  imports: [CopyBlockComponent, RouterLink],
  templateUrl: './guide-management.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideManagementComponent {
  protected readonly error = JSON.stringify(
    { code: 'SPACES_NOT_FREE', message: 'Space 12 is already reserved on 2026-12-17' },
    null,
    2,
  );
}
