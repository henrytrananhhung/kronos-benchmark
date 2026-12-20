import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { Observable } from 'rxjs';
import { ApiError, toApiError } from '../../../../core/services/api-error';
import { ApplicationsService } from '../../../../core/services/applications.service';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ApplicationAccess, ApplicationSummary } from '../../../../shared/models/application.model';

/**
 * Who may run an application besides its owner: the owner adds registered participants and removes them again. The
 * backend decides who can be added; this only shows its answer.
 */
@Component({
  selector: 'kronos-share-dialog',
  imports: [
    DatePipe,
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

  protected readonly access = signal<ApplicationAccess | null>(null);
  protected readonly chosen = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<ApiError | null>(null);

  constructor() {
    this.apply(this.applications.access(this.application.id));
  }

  protected grant(): void {
    const email = this.chosen();
    if (email) {
      this.apply(this.applications.grantAccess(this.application.id, email));
    }
  }

  protected revoke(email: string): void {
    this.apply(this.applications.revokeAccess(this.application.id, email));
  }

  private apply(call: Observable<ApplicationAccess>): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (access) => {
        this.access.set(access);
        this.chosen.set(null);
        this.busy.set(false);
      },
      error: (error: unknown) => {
        this.error.set(toApiError(error));
        this.busy.set(false);
      },
    });
  }
}
