import { ChangeDetectionStrategy, Component } from '@angular/core';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';

/** Section "Authentication" of the Integration Guide: the management key and the logins are two things. */
@Component({
  selector: 'kronos-guide-authentication',
  imports: [CopyBlockComponent, MessageComponent],
  templateUrl: './guide-authentication.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideAuthenticationComponent {
  protected readonly bearer = headers({ Authorization: 'Bearer example-token-1001' });
  protected readonly basic = headers({ Authorization: 'Basic dXNlci0xMDAxOmV4YW1wbGU=' });
  protected readonly several = headers({
    'X-Session-Token': 'example-token-1001',
    'X-Tenant': 'benchmark',
  });
}

function headers(values: Record<string, string>): string {
  return JSON.stringify({ headers: values }, null, 2);
}
