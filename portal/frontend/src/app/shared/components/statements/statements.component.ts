import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Statement } from '~/shared/utils/statements';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';

/** The four statements side by side, each with what it means and what it does not mean. There is no combined badge. */
@Component({
  selector: 'kronos-statements',
  imports: [DatePipe, RouterLink, StatusIndicatorComponent],
  templateUrl: './statements.component.html',
  styleUrl: './statements.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatementsComponent {
  readonly statements = input.required<Statement[]>();
}
