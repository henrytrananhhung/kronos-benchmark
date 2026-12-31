import { DatePipe } from '@angular/common';
import {
  booleanAttribute,
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Statement } from '~/shared/utils/statements';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';

/** The four statements side by side, each with what it means and what it does not mean. There is no combined badge. */
@Component({
  selector: 'kronos-statements',
  imports: [DatePipe, MatButtonModule, RouterLink, StatusIndicatorComponent],
  templateUrl: './statements.component.html',
  styleUrl: './statements.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatementsComponent {
  readonly statements = input.required<Statement[]>();
  /** Where they stand above the actual task of a page: the explanations come on request. */
  readonly compact = input(false, { transform: booleanAttribute });

  protected readonly asked = signal(false);
  protected readonly explained = computed(() => !this.compact() || this.asked());
}
