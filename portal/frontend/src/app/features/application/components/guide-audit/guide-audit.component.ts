import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { EndpointExamplesComponent } from '../endpoint-examples/endpoint-examples.component';

/** Section "Audit" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-audit',
  imports: [EndpointExamplesComponent, MessageComponent],
  templateUrl: './guide-audit.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideAuditComponent {}
