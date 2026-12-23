import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { Subscription, switchMap, takeWhile, timer } from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';
import { MessageComponent } from '~/shared/components/message/message.component';
import { ChangeOutcomesComponent } from '../components/change-outcomes/change-outcomes.component';
import { AdminAccess, Freshness, Participant } from '../models/admin.model';
import { AdminService } from '../services/admin.service';

const POLL_MILLIS = 3_000;

const FRESHNESS: Record<Freshness, string> = {
  FRESH: 'current',
  STALE: 'older than 5 minutes: participants still enter, changes wait',
  OLD: 'older than 15 minutes: participants are refused until the monitor reads the policy again',
  MISSING: 'not read yet',
};

/** Admin → Access: who may enter Kronos, and adding and removing participants in the IAP policy (decision 107). */
@Component({
  selector: 'kronos-access-page',
  imports: [
    ChangeOutcomesComponent,
    DatePipe,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MessageComponent,
    RouterLink,
  ],
  templateUrl: './access-page.component.html',
  styleUrls: ['../../../shared/styles/people.scss', './access-page.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AccessPageComponent {
  private readonly admin = inject(AdminService);
  private readonly destroyRef = inject(DestroyRef);
  private polling?: Subscription;

  protected readonly access = signal<AdminAccess | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  protected readonly busy = signal(false);
  protected readonly search = signal('');
  protected readonly selected = signal<ReadonlySet<string>>(new Set());
  protected readonly toAdd = signal('');

  protected readonly shown = computed(() => {
    const term = this.search().trim().toLowerCase();
    const people = this.access()?.participants ?? [];
    return term ? people.filter((person) => person.email.includes(term)) : people;
  });

  /** The addresses typed for adding, split at commas, semicolons, spaces and new lines. */
  protected readonly addresses = computed(() =>
    this.toAdd()
      .split(/[\s,;]+/)
      .map((address) => address.trim())
      .filter((address) => address.length > 0),
  );

  constructor() {
    this.load();
  }

  protected freshness(value: Freshness): string {
    return FRESHNESS[value];
  }

  protected status(person: Participant): string {
    switch (person.status) {
      case 'ADDING':
        return 'Being added';
      case 'REMOVING':
        return 'Being removed; Kronos refuses this person already';
      default:
        return person.addedAt ? 'Granted; IAP can take 2 to 7 minutes or more' : 'Granted';
    }
  }

  protected toggle(email: string, checked: boolean): void {
    const next = new Set(this.selected());
    if (checked) {
      next.add(email);
    } else {
      next.delete(email);
    }
    this.selected.set(next);
  }

  protected load(): void {
    this.admin
      .access()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (access) => {
          this.access.set(access);
          this.error.set(null);
          if (access.pending.length > 0) {
            this.poll();
          }
        },
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }

  protected add(): void {
    this.send(this.addresses(), [], () => this.toAdd.set(''));
  }

  protected removeSelected(): void {
    this.send([], [...this.selected()], () => this.selected.set(new Set()));
  }

  private send(add: string[], remove: string[], done: () => void): void {
    this.busy.set(true);
    this.admin
      .change(add, remove)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.busy.set(false);
          done();
          this.load();
        },
        error: (error: unknown) => {
          this.busy.set(false);
          this.error.set(toApiError(error));
        },
      });
  }

  /** Reads the page again until the monitor has answered every change. */
  private poll(): void {
    if (this.polling && !this.polling.closed) {
      return;
    }
    this.polling = timer(POLL_MILLIS, POLL_MILLIS)
      .pipe(
        switchMap(() => this.admin.access()),
        takeWhile((access) => access.pending.length > 0, true),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (access) => this.access.set(access),
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }
}
