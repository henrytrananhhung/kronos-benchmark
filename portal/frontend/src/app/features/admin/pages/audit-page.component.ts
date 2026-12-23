import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { MessageComponent } from '../../../shared/components/message/message.component';
import { AuditLine } from '../models/admin.model';
import { AdminService } from '../services/admin.service';

/** Admin → Audit: what administrators, owners and the monitor did, newest first (decisions 106 and 107). */
@Component({
  selector: 'kronos-audit-page',
  imports: [
    DatePipe,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    RouterLink,
  ],
  templateUrl: './audit-page.component.html',
  styleUrl: './audit-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditPageComponent {
  private readonly admin = inject(AdminService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly periods = [1, 7, 30, 90, 365];
  protected readonly days = signal(30);
  protected readonly actor = signal('');
  protected readonly action = signal('');
  protected readonly lines = signal<AuditLine[] | null>(null);
  protected readonly error = signal<ApiError | null>(null);

  constructor() {
    this.load();
  }

  protected load(): void {
    this.admin
      .audit(this.days(), this.actor(), this.action())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (lines) => {
          this.lines.set(lines);
          this.error.set(null);
        },
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }
}
