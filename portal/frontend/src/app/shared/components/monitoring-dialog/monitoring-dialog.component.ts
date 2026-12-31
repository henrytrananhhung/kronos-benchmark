import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { Observable, Subject, switchMap, takeWhile, tap } from 'rxjs';
import { MonitoringService } from '~/core/services/monitoring.service';
import { ApplicationSummary } from '~/shared/models/application.model';
import {
  ComponentState,
  Hosting,
  MonitoredResource,
  MonitoringSettings,
  ResourceType,
} from '~/shared/models/monitoring.model';
import { LARGE_DIALOG } from '~/shared/utils/dialogs';
import { poll } from '~/shared/utils/polling';
import { PortalCall } from '~/shared/utils/portal-call';
import { CopyBlockComponent } from '../copy-block/copy-block.component';
import { GuideLinkComponent } from '../guide-link/guide-link.component';
import { MessageComponent } from '../message/message.component';
import { StatusIndicatorComponent } from '../status-indicator/status-indicator.component';

const CHECK_MILLIS = 3_000;

export interface MonitoringDialogData {
  application: ApplicationSummary;
  /** Administrators approve the project of every owner. */
  administers: boolean;
}

/** Completes when the dialog is closed. What it has changed is saved already. */
export function openMonitoring(dialog: MatDialog, data: MonitoringDialogData): Observable<void> {
  return dialog
    .open<MonitoringDialogComponent, MonitoringDialogData, void>(MonitoringDialogComponent, {
      ...LARGE_DIALOG,
      data,
      width: '60rem',
    })
    .afterClosed();
}

type ResourceForm = FormGroup<{ name: FormControl<string>; region: FormControl<string> }>;

const KINDS: Record<ResourceType, string> = {
  CLOUD_RUN: 'Cloud Run service',
  CLOUD_SQL: 'Cloud SQL instance',
  REDIS: 'Memorystore for Redis instance',
  KRONOS_VM: 'Kronos load generator',
};

const STATES: Record<ComponentState, { status: string; label: string }> = {
  NOT_CONFIGURED: { status: 'MISSING', label: 'Not configured' },
  NOT_CHECKED: { status: 'WAITING', label: 'Not checked yet' },
  READY: { status: 'OK', label: 'Ready' },
  ACCESS_DENIED: { status: 'PROBLEM', label: 'Access denied' },
  MISCONFIGURED: { status: 'PROBLEM', label: 'Misconfigured' },
  UNAVAILABLE: { status: 'PROBLEM', label: 'Monitoring data unavailable' },
};

/**
 * Where the application runs, which Google Cloud resources Kronos reads after a run, the approval of an administrator,
 * whether the access works, and the confirmation that nothing is left out. On a Kronos with monitoring, official
 * benchmarks need all of it for Cloud Run and Cloud SQL, and nothing for Redis (decision 108); trials and custom
 * benchmarks need none. The backend checks every name and decides whether an official run can start; this dialog only
 * shows its answer.
 */
@Component({
  selector: 'kronos-monitoring-dialog',
  imports: [
    CopyBlockComponent,
    DatePipe,
    GuideLinkComponent,
    MatButtonModule,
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
      heading: '2. Required for official benchmarks',
      title: 'Cloud Run',
      purpose: 'Runs the application. The report shows its instances, CPU, memory and scaling.',
      one: 'Cloud Run service',
      first: 'Add a Cloud Run service',
      name: 'Service name',
      region: true,
    },
    {
      key: 'cloudSql',
      type: 'CLOUD_SQL',
      list: this.form.controls.cloudSql,
      heading: null,
      title: 'Cloud SQL',
      purpose:
        'Stores the reservations and balances. The report shows its CPU, memory and connections.',
      one: 'Cloud SQL instance',
      first: 'Add a Cloud SQL instance',
      name: 'Instance ID',
      region: false,
    },
    {
      key: 'redis',
      type: 'REDIS',
      list: this.form.controls.redis,
      heading: '3. Optional',
      title: 'Memorystore for Redis',
      purpose:
        'Adds measurements of a cache to the report. You decide whether you want them; they never stop a benchmark.',
      one: 'Redis instance',
      first: 'Add Redis monitoring',
      name: 'Instance ID',
      region: true,
    },
  ] as const;
  protected readonly where = new FormControl<Hosting | null>(null);
  protected readonly platform = new FormControl('', { nonNullable: true });
  protected readonly place = toSignal(this.where.valueChanges, { initialValue: null });
  private readonly platformText = toSignal(this.platform.valueChanges, { initialValue: '' });
  /** Whether a name differs from what is saved. */
  private readonly changed = signal(false);
  private readonly placeChanged = computed(() => {
    const current = this.settings();
    const place = this.place();
    return (
      !!current &&
      place !== null &&
      (place !== current.where ||
        (place === 'GOOGLE_CLOUD_UNSUPPORTED' &&
          (this.platformText().trim() || null) !== current.platform))
    );
  });
  protected readonly unsaved = computed(() => this.changed() || this.placeChanged());

  /** How far each kind is, as the backend says. */
  protected readonly states = computed(() => {
    const states: Partial<Record<ResourceType, ShownState>> = {};
    for (const { type, required, state, problems } of this.settings()?.components ?? []) {
      const { status, label } = STATES[state];
      states[type] = {
        label,
        problems,
        optional: !required,
        status: required
          ? status
          : state === 'NOT_CONFIGURED'
            ? 'OPTIONAL'
            : status === 'PROBLEM'
              ? 'WARNING'
              : status,
      };
    }
    return states;
  });
  /** What stops an official run. What a kind needs is said at the kind, and only named here. */
  protected readonly openPoints = computed(() => {
    const kinds = this.groups.map(({ type, title }) => ({ title, state: this.states()[type] }));
    const points = (this.settings()?.officialProblems ?? []).map((problem) => {
      const kind = kinds.find(({ state }) => state?.problems.includes(problem));
      return kind ? `${kind.title}: ${kind.state!.label.toLowerCase()}, see step 2` : problem;
    });
    return [...new Set(points)];
  });
  /** Whether a role is missing: a new one takes a while. */
  protected readonly refused = computed(() =>
    (this.settings()?.components ?? []).some(({ state }) => state === 'ACCESS_DENIED'),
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

  protected unnamed(type: ResourceType): MonitoredResource[] {
    return (this.settings()?.unnamed ?? []).filter((resource) => resource.type === type);
  }

  protected notPart(type: ResourceType): MonitoredResource[] {
    return (this.settings()?.notPart ?? []).filter((resource) => resource.type === type);
  }

  /** Saves the place first, then the names. When the names are refused, the place is saved and the names stay typed. */
  protected save(): void {
    const names = this.changed() && this.place() !== 'OUTSIDE_GOOGLE_CLOUD';
    if (this.placeChanged()) {
      const saved = this.savePlace(this.place()!);
      this.apply(
        names
          ? saved.pipe(
              tap((settings) => this.settings.set(settings)),
              switchMap(() => this.saveNames()),
            )
          : saved,
      );
    } else if (names) {
      this.apply(this.saveNames());
    }
  }

  /** What is marked as not part of the application stays. */
  private savePlace(where: Hosting): Observable<MonitoringSettings> {
    return this.monitoring.hosting(
      this.application.id,
      where,
      where === 'GOOGLE_CLOUD_UNSUPPORTED' ? this.platform.value.trim() : null,
      this.settings()?.notPart ?? [],
    );
  }

  /** A row in which nothing was entered is no resource. */
  private saveNames(): Observable<MonitoringSettings> {
    const resources = this.groups.flatMap(({ type, list, region }) =>
      list
        .getRawValue()
        .map((row) => ({ name: row.name.trim(), region: row.region.trim() }))
        .filter((row) => row.name !== '' || row.region !== '')
        .map((row) => ({ type, name: row.name, region: region ? row.region : null })),
    );
    return this.monitoring.save(
      this.application.id,
      this.form.controls.projectId.value.trim(),
      resources,
    );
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
    this.apply(this.monitoring.confirm(this.application.id));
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
    this.where.setValue(settings.where);
    this.platform.setValue(settings.platform ?? '');
    this.form.controls.projectId.setValue(settings.projectId ?? '');
    for (const { type, list } of this.groups) {
      list.clear();
      settings.resources
        .filter((resource) => resource.type === type)
        .forEach((resource) => list.push(resourceForm(resource)));
      // A required kind begins with a row to fill in. An optional one begins with its button.
      if (list.length === 0 && type !== 'REDIS') {
        list.push(resourceForm());
      }
    }
    this.form.markAsPristine();
    this.changed.set(false);
  }
}

interface ShownState {
  status: string;
  label: string;
  problems: string[];
  optional: boolean;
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
