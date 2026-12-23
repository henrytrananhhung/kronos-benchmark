import { DatePipe, LowerCasePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Observable } from 'rxjs';
import { ApiError, toApiError } from '../../../../core/services/api-error';
import { ApplicationsService } from '../../../../core/services/applications.service';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import {
  ApplicationAccess,
  ApplicationSummary,
  GrantableRole,
} from '../../../../shared/models/application.model';

/** The roles an owner can give, with what they allow. */
const ROLES: { role: GrantableRole; label: string }[] = [
  { role: 'VIEWER', label: 'Viewer' },
  { role: 'RUNNER', label: 'Runner' },
];

/**
 * Who may use an application besides its owner, and in which role: one or several registered participants, or all of
 * them. The backend decides who can get a role and what each role allows; this only shows its answer.
 */
@Component({
  selector: 'kronos-share-dialog',
  imports: [
    DatePipe,
    LowerCasePipe,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatSelectModule,
    MessageComponent,
  ],
  templateUrl: './share-dialog.component.html',
  styleUrl: './share-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ShareDialogComponent {
  protected readonly application = inject<ApplicationSummary>(MAT_DIALOG_DATA);
  private readonly applications = inject(ApplicationsService);

  protected readonly roles = ROLES;
  protected readonly access = signal<ApplicationAccess | null>(null);
  protected readonly chosen = signal<string[]>([]);
  protected readonly role = signal<GrantableRole>('VIEWER');
  protected readonly busy = signal(false);
  protected readonly error = signal<ApiError | null>(null);

  constructor() {
    this.apply(this.applications.access(this.application.id));
  }

  protected labelOf(role: GrantableRole): string {
    return ROLES.find((choice) => choice.role === role)!.label;
  }

  protected grant(): void {
    const emails = this.chosen();
    if (emails.length > 0) {
      this.apply(this.applications.grantAccess(this.application.id, emails, this.role()));
    }
  }

  protected changeRole(email: string, role: GrantableRole): void {
    this.apply(this.applications.changeRole(this.application.id, email, role));
  }

  protected revoke(email: string): void {
    this.apply(this.applications.revokeAccess(this.application.id, email));
  }

  /** @param role null ends the sharing with all participants */
  protected shareWithEveryone(role: GrantableRole | null): void {
    this.apply(
      role === null
        ? this.applications.unshareWithEveryone(this.application.id)
        : this.applications.shareWithEveryone(this.application.id, role),
    );
  }

  private apply(call: Observable<ApplicationAccess>): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (access) => {
        this.access.set(access);
        this.chosen.set([]);
        this.busy.set(false);
      },
      error: (error: unknown) => {
        this.error.set(toApiError(error));
        this.busy.set(false);
      },
    });
  }
}
