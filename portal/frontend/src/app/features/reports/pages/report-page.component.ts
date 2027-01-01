import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { Router, RouterLink } from '@angular/router';
import { catchError, of, startWith, Subject, switchMap, takeWhile, tap } from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';
import { MonitoringService } from '~/core/services/monitoring.service';
import { ResultsService } from '~/core/services/results.service';
import { RunsService } from '~/core/services/runs.service';
import { AppIdentityComponent } from '~/shared/components/app-identity/app-identity.component';
import { PendingCleanupComponent } from '~/shared/components/pending-cleanup/pending-cleanup.component';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { StatusIndicatorComponent } from '~/shared/components/status-indicator/status-indicator.component';
import { Infrastructure } from '~/shared/models/monitoring.model';
import { RunResult } from '~/shared/models/result.model';
import { RunProgress } from '~/shared/models/run.model';
import { poll } from '~/shared/utils/polling';
import { BenchmarkConfigurationComponent } from '../components/benchmark-configuration/benchmark-configuration.component';
import { ChecksTableComponent } from '../components/checks-table/checks-table.component';
import { DeliverySectionComponent } from '../components/delivery-section/delivery-section.component';
import { FunctionalSectionComponent } from '../components/functional-section/functional-section.component';
import { GeneratorSectionComponent } from '../components/generator-section/generator-section.component';
import { InfrastructureSectionComponent } from '../components/infrastructure-section/infrastructure-section.component';
import { KeyFiguresComponent } from '../components/key-figures/key-figures.component';
import { PerformanceSectionComponent } from '../components/performance-section/performance-section.component';
import { ReportAccessComponent } from '../components/report-access/report-access.component';
import { ReportAppendixComponent } from '../components/report-appendix/report-appendix.component';
import { ReportSummaryComponent } from '../components/report-summary/report-summary.component';
import { SectionNavigationComponent } from '../components/section-navigation/section-navigation.component';
import { UnverifiedRequirementsComponent } from '../components/unverified-requirements/unverified-requirements.component';
import { timeZoneAt } from '../utils/report-time';
import { requirementRows } from '../utils/requirement-groups';

/** Google publishes its measurements some minutes after the load, so asking more often finds nothing. */
const INFRASTRUCTURE_MILLIS = 30_000;

/** The result of one run, made for reading on the screen and on paper. */
@Component({
  selector: 'kronos-report-page',
  // Printing shows the details too; on the screen they stay closed until somebody opens them.
  host: { '(window:beforeprint)': 'openDetails()' },
  imports: [
    AppIdentityComponent,
    BenchmarkConfigurationComponent,
    ChecksTableComponent,
    DatePipe,
    DeliverySectionComponent,
    FunctionalSectionComponent,
    GeneratorSectionComponent,
    GuideLinkComponent,
    InfrastructureSectionComponent,
    KeyFiguresComponent,
    MatButtonModule,
    MessageComponent,
    PendingCleanupComponent,
    PerformanceSectionComponent,
    ReportAccessComponent,
    ReportAppendixComponent,
    ReportSummaryComponent,
    RouterLink,
    SectionNavigationComponent,
    StatusIndicatorComponent,
    UnverifiedRequirementsComponent,
  ],
  templateUrl: './report-page.component.html',
  styleUrl: './report-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ReportPageComponent {
  private readonly results = inject(ResultsService);
  private readonly router = inject(Router);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly runs = inject(RunsService);

  /** From the address. */
  readonly runId = input.required<string>();

  protected readonly result = signal<RunResult | null>(null);
  protected readonly error = signal<ApiError | null>(null);
  /** The state of the run, for its test data. Apart from the result. */
  protected readonly progress = signal<RunProgress | null>(null);
  private readonly followAgain = new Subject<void>();
  private readonly monitoring = inject(MonitoringService);
  /** Evidence about the infrastructure. It arrives after the result and never changes it. */
  protected readonly infrastructure = signal<Infrastructure | null>(null);
  protected readonly infrastructureProblem = signal<ApiError | null>(null);
  private readonly readInfrastructure = new Subject<void>();
  protected readonly workloads = computed(() =>
    (this.result()?.executions ?? []).map(({ workload }) => workload.id),
  );
  protected readonly several = computed(() => this.workloads().length > 1);
  /** A load that Kronos cannot account for needs a review. Nothing else of the measurements can change the verdict. */
  protected readonly loadDecides = computed(() =>
    (this.result()?.executions ?? []).some(({ checks }) =>
      requirementRows(checks, 'LOAD').rows.some(({ open }) => open),
    ),
  );
  /** Of the reader, like every time of the report. */
  protected readonly timeZone = computed(() => timeZoneAt(this.result()?.startedAt ?? Date.now()));

  constructor() {
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.results.find(runId).pipe(
            catchError((error: unknown) => {
              this.error.set(toApiError(error));
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((result) => this.result.set(result));
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.followAgain.pipe(
            startWith(undefined),
            switchMap(() =>
              poll(2_000, () => this.runs.find(runId)).pipe(
                takeWhile((progress) => progress.pendingCleanup?.state === 'CLEANING', true),
              ),
            ),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((progress) => this.progress.set(progress));
    toObservable(this.runId)
      .pipe(
        switchMap((runId) =>
          this.readInfrastructure.pipe(
            startWith(undefined),
            switchMap(() =>
              poll(INFRASTRUCTURE_MILLIS, () =>
                this.monitoring.infrastructure(runId).pipe(
                  tap({
                    error: (error: unknown) => this.infrastructureProblem.set(toApiError(error)),
                  }),
                ),
              ).pipe(takeWhile(({ pending }) => pending, true)),
            ),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((infrastructure) => {
        this.infrastructureProblem.set(null);
        this.infrastructure.set(infrastructure);
      });
  }

  /** Asks for the measurements of this run once more, and follows them until they are there. */
  protected collectAgain(): void {
    this.monitoring.collectAgain(this.runId()).subscribe({
      next: (infrastructure) => {
        this.infrastructure.set(infrastructure);
        this.readInfrastructure.next();
      },
      error: (error: unknown) => this.infrastructureProblem.set(toApiError(error)),
    });
  }

  /** The worker was asked to clean up: follow it until it is done. */
  protected cleanupRequested(progress: RunProgress): void {
    this.progress.set(progress);
    this.followAgain.next();
  }

  protected leave(): void {
    void this.router.navigate(['/reports']);
  }

  /** Goes to a part of the report without changing the address, so that the router is not involved. */
  protected jump(id: string): void {
    const target = this.host.nativeElement.querySelector<HTMLElement>(`[id="${id}"]`);
    if (target instanceof HTMLDetailsElement) {
      target.open = true;
    }
    target?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  protected openDetails(): void {
    this.host.nativeElement
      .querySelectorAll<HTMLDetailsElement>('details.report-details')
      .forEach((details) => (details.open = true));
  }

  protected print(): void {
    this.openDetails();
    window.print();
  }
}
