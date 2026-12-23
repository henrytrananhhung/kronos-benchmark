import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { Observable, Subject, switchMap, takeWhile } from 'rxjs';
import { MonitoringService } from '~/core/services/monitoring.service';
import { CopyBlockComponent } from '~/shared/components/copy-block/copy-block.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { ApplicationSummary } from '~/shared/models/application.model';
import {
  Hosting,
  MISSING_REASONS,
  MissingReason,
  MonitoredResource,
  MonitoringSettings,
  ResourceType,
} from '~/shared/models/monitoring.model';
import { poll } from '~/shared/utils/polling';
import { PortalCall } from '~/shared/utils/portal-call';

const CHECK_MILLIS = 3_000;

export interface MonitoringDialogData {
  application: ApplicationSummary;
  /** Administrators approve the project of every owner. */
  administers: boolean;
}

type ResourceForm = FormGroup<{ name: FormControl<string>; region: FormControl<string> }>;

const KINDS: Record<ResourceType, string> = {
  CLOUD_RUN: 'Cloud Run service',
  CLOUD_SQL: 'Cloud SQL instance',
  REDIS: 'Memorystore for Redis instance',
  KRONOS_VM: 'Kronos load generator',
};

/**
 * Where the application runs, which Google Cloud resources Kronos reads after a run, the approval of an administrator,
 * whether the access works, and the confirmation that nothing is left out. Official benchmarks on a Kronos with
 * monitoring need all of it (decision 108); trials and custom benchmarks need none. The backend checks every name and
 * decides whether an official run can start; this dialog only shows its answer.
 */
@Component({
  selector: 'kronos-monitoring-dialog',
  imports: [
    CopyBlockComponent,
    DatePipe,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatRadioModule,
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
  private readonly call = new PortalCall();
  protected readonly busy = this.call.busy;
  protected readonly error = this.call.error;

  protected readonly form = new FormGroup({
    projectId: new FormControl('', { nonNullable: true }),
    cloudRun: new FormArray<ResourceForm>([]),
    cloudSql: new FormArray<ResourceForm>([]),
    redis: new FormArray<ResourceForm>([]),
  });
  /** The resources somebody can name, in the order of the form. Google finds a database without its region. */
  protected readonly groups = [
    {
      key: 'cloudRun',
      type: 'CLOUD_RUN',
      list: this.form.controls.cloudRun,
      title: 'Cloud Run services',
      one: 'Cloud Run service',
      name: 'Service name',
      region: true,
    },
    {
      key: 'cloudSql',
      type: 'CLOUD_SQL',
      list: this.form.controls.cloudSql,
      title: 'Cloud SQL instances',
      one: 'Cloud SQL instance',
      name: 'Instance ID',
      region: false,
    },
    {
      key: 'redis',
      type: 'REDIS',
      list: this.form.controls.redis,
      title: 'Memorystore for Redis instances',
      one: 'Redis instance',
      name: 'Instance ID',
      region: true,
    },
  ] as const;
  protected readonly where = new FormControl<Hosting | null>(null);
  protected readonly platform = new FormControl('', { nonNullable: true });
  protected readonly kinds = KINDS;
  protected readonly changed = signal(false);
  /** Kinds that Kronos could not look for and that the person has ticked as not used. */
  protected readonly unused = signal<ResourceType[]>([]);
  /** Whether a confirmation is still needed: none for the settings of now, or one that does not name every kind. */
  protected readonly needsConfirmation = computed(() => {
    const current = this.settings();
    return (
      !!current &&
      (!current.confirmed || current.apiDisabled.some((type) => !current.notUsed.includes(type)))
    );
  });
  protected readonly canConfirm = computed(() => {
    const current = this.settings();
    return (
      !!current &&
      this.needsConfirmation() &&
      current.apiDisabled.every((type) => this.unused().includes(type))
    );
  });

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
          poll(CHECK_MILLIS, () => this.monitoring.settings(this.application.id), {
            first: CHECK_MILLIS,
          }).pipe(takeWhile(({ checking }) => checking, true)),
        ),
        takeUntilDestroyed(),
      )
      // The form stays as it is: somebody may be typing.
      .subscribe((settings) => this.settings.set(settings));
    this.apply(this.monitoring.settings(this.application.id));
  }

  /** Saves the place; what is marked as not part of the application stays. */
  protected saveHosting(): void {
    const where = this.where.value;
    if (where) {
      this.apply(
        this.monitoring.hosting(
          this.application.id,
          where,
          where === 'GOOGLE_CLOUD_UNSUPPORTED' ? this.platform.value.trim() : null,
          this.settings()?.notPart ?? [],
        ),
      );
    }
  }

  /** Marks a resource that Google lists in the project as not serving this application, or takes the mark back. */
  protected markNotPart(resource: MonitoredResource, notPart: boolean): void {
    const current = this.settings();
    if (!current?.where) {
      return;
    }
    const others = current.notPart.filter((known) => !same(known, resource));
    this.apply(
      this.monitoring.hosting(
        this.application.id,
        current.where,
        current.platform,
        notPart ? [...others, resource] : others,
      ),
    );
  }

  protected confirm(): void {
    this.apply(this.monitoring.confirm(this.application.id, this.unused()));
  }

  protected markUnused(type: ResourceType, unused: boolean): void {
    const others = this.unused().filter((known) => known !== type);
    this.unused.set(unused ? [...others, type] : others);
  }

  protected approveOutside(): void {
    this.apply(this.monitoring.approveOutside(this.application.id));
  }

  protected withdrawOutside(): void {
    this.apply(this.monitoring.withdrawOutside(this.application.id));
  }

  protected describe(resource: MonitoredResource): string {
    return `${KINDS[resource.type]} ${resource.name}${resource.region ? ` (${resource.region})` : ''}`;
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
    const { projectId, cloudRun, cloudSql, redis } = this.form.getRawValue();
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
      ...redis.map(({ name, region }) => ({
        type: 'REDIS' as const,
        name: name.trim(),
        region: region.trim(),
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

  private apply(change: Observable<MonitoringSettings>): void {
    this.call.send(change, (settings) => {
      this.show(settings);
      if (settings.checking) {
        this.followCheck.next();
      }
    });
  }

  private show(settings: MonitoringSettings): void {
    this.settings.set(settings);
    this.unused.set(settings.notUsed.filter((type) => settings.apiDisabled.includes(type)));
    this.where.setValue(settings.where);
    this.platform.setValue(settings.platform ?? '');
    this.form.controls.projectId.setValue(settings.projectId ?? '');
    for (const { type, list } of this.groups) {
      list.clear();
      settings.resources
        .filter((resource) => resource.type === type)
        .forEach((resource) => list.push(resourceForm(resource)));
    }
    if (settings.resources.length === 0) {
      this.form.controls.cloudRun.push(resourceForm());
    }
    this.form.markAsPristine();
    this.changed.set(false);
  }
}

function same(one: MonitoredResource, other: MonitoredResource): boolean {
  return one.type === other.type && one.name === other.name && one.region === other.region;
}

function resourceForm(resource?: MonitoredResource): ResourceForm {
  return new FormGroup({
    name: new FormControl(resource?.name ?? '', { nonNullable: true }),
    region: new FormControl(resource?.region ?? '', { nonNullable: true }),
  });
}
