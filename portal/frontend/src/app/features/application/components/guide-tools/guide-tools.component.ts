import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageComponent } from '~/shared/components/message/message.component';

/** Section "Tools for development" of the Integration Guide. Every tool is optional. */
@Component({
  selector: 'kronos-guide-tools',
  imports: [MessageComponent, RouterLink],
  templateUrl: './guide-tools.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideToolsComponent {}
