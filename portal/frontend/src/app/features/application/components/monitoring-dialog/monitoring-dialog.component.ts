import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import {
  EMPTY,
  catchError,
  exhaustMap,
  Observable,
  Subject,
  switchMap,
  takeWhile,
  timer,
} from 'rxjs';
import { ApiError, toApiError } from '../../../../core/services/api-error';
import { MonitoringService } from '../../../../core/services/monitoring.service';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary } from '../../../../shared/models/application.model';
import {
  MISSING_REASONS,
  MissingReason,
  MonitoredResource,
  MonitoringSettings,
} from '../../../../shared/models/monitoring.model';

const CHECK_MILLIS = 3_000;

export interface MonitoringDialogData {
  application: ApplicationSummary;
  /** Administrators approve the project of every owner. */
  administers: boolean;
}

type ResourceForm = FormGroup<{ name: FormControl<string>; region: FormControl<string> }>;

/**
 * Which Google Cloud resources Kronos reads after a run, the approval of an administrator, and whether the access works.
 * All of it is optional and apart from the configuration of the application. The backend checks every name.
 */
@Component({
  selector: 'kronos-monitoring-dialog',
  imports: [
    CopyBlockComponent,
    DatePipe,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MessageComponent,
    ReactiveFormsModule,
    StatusIndicatorComponent,
  ],
  templateUrl: './monitoring-dialog.component.html',
  styleUrl: './monitoring-dialog.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MonitoringDialogComponent {
  private readonly data = inject<MonitoringDialogData>(MAT_DIALOG_DATA);
  protected readonly application = this.data.application;
  protected readonly administers = this.data.administers;
  private readonly monitoring = inject(MonitoringService);
  private readonly followCheck = new Subject<void>();

  protected readonly settings = signal<MonitoringSettings | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<ApiError | null>(null);

  protected readonly form = new FormGroup({
    projectId: new FormControl('', { nonNullable: true }),
    cloudRun: new FormArray<ResourceForm>([]),
    cloudSql: new FormArray<ResourceForm>([]),
  });
  protected readonly changed = signal(false);

  protected readonly checked = computed(() =>
    (this.settings()?.check?.resources ?? []).map(({ resource, configuration, metrics }) => ({
      name: resource.name,
      ok: !configuration && !metrics,
      text:
        !configuration && !metrics
          ? 'Configuration and measurements can be read'
          : [
              configuration && `Configuration: ${MISSING_REASONS[configuration]}`,
              metrics && `Measurements: ${MISSING_REASONS[metrics]}`,
            ]
              .filter(Boolean)
              .join('. '),
    })),
  );
  /** A missing role and a wrong name are for the participant; the other reasons are explained as they are. */
  protected readonly refused = computed(() =>
    (this.settings()?.check?.resources ?? []).some(({ configuration, metrics }) =>
      ([configuration, metrics] as (MissingReason | null | undefined)[]).includes('NO_PERMISSION'),
    ),
  );

  constructor() {
    this.form.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.changed.set(this.form.dirty));
    this.followCheck
      .pipe(
        switchMap(() =>
          timer(CHECK_MILLIS, CHECK_MILLIS).pipe(
            exhaustMap(() =>
              this.monitoring.settings(this.application.id).pipe(catchError(() => EMPTY)),
            ),
            takeWhile(({ checking }) => checking, true),
          ),
        ),
        takeUntilDestroyed(),
      )
      // The form stays as it is: somebody may be typing.
      .subscribe((settings) => this.settings.set(settings));
    this.apply(this.monitoring.settings(this.application.id));
  }

  protected add(list: FormArray<ResourceForm>): void {
    list.push(resourceForm());
    this.touched();
  }

  protected remove(list: FormArray<ResourceForm>, index: number): void {
    list.removeAt(index);
    this.touched();
  }

  protected save(): void {
    const { projectId, cloudRun, cloudSql } = this.form.getRawValue();
    const resources: MonitoredResource[] = [
      ...cloudRun.map(({ name, region }) => ({
        type: 'CLOUD_RUN' as const,
        name: name.trim(),
        region: region.trim(),
      })),
      ...cloudSql.map(({ name }) => ({
        type: 'CLOUD_SQL' as const,
        name: name.trim(),
        region: null,
      })),
    ];
    this.apply(this.monitoring.save(this.application.id, projectId.trim(), resources));
  }

  protected turnOff(): void {
    this.apply(this.monitoring.turnOff(this.application.id));
  }

  /** Approves the project that the administrator sees, not one that was saved in the meantime. */
  protected approve(projectId: string): void {
    this.apply(this.monitoring.approve(this.application.id, projectId));
  }

  protected withdraw(): void {
    this.apply(this.monitoring.withdraw(this.application.id));
  }

  protected check(): void {
    this.apply(this.monitoring.check(this.application.id));
  }

  private touched(): void {
    this.form.markAsDirty();
    this.changed.set(true);
  }

  private apply(call: Observable<MonitoringSettings>): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (settings) => {
        this.show(settings);
        this.busy.set(false);
        if (settings.checking) {
          this.followCheck.next();
        }
      },
      error: (error: unknown) => {
        this.error.set(toApiError(error));
        this.busy.set(false);
      },
    });
  }

  private show(settings: MonitoringSettings): void {
    this.settings.set(settings);
    const lists = {
      CLOUD_RUN: this.form.controls.cloudRun,
      CLOUD_SQL: this.form.controls.cloudSql,
    };
    this.form.controls.projectId.setValue(settings.projectId ?? '');
    for (const type of ['CLOUD_RUN', 'CLOUD_SQL'] as const) {
      lists[type].clear();
      settings.resources
        .filter((resource) => resource.type === type)
        .forEach((resource) => lists[type].push(resourceForm(resource)));
    }
    if (settings.resources.length === 0) {
      lists.CLOUD_RUN.push(resourceForm());
    }
    this.form.markAsPristine();
    this.changed.set(false);
  }
}

function resourceForm(resource?: MonitoredResource): ResourceForm {
  return new FormGroup({
    name: new FormControl(resource?.name ?? '', { nonNullable: true }),
    region: new FormControl(resource?.region ?? '', { nonNullable: true }),
  });
}
