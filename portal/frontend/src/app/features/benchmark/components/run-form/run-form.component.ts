import { DecimalPipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  NonNullableFormBuilder,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { catchError, debounceTime, map, merge, of, startWith, switchMap, tap } from 'rxjs';
import { toApiError } from '../../../../core/services/api-error';
import { forEachOperation, OPERATIONS, WITH_MINIMUM } from '../../../../shared/models/operations';
import {
  OperationMix,
  Preset,
  RunOptions,
  StartRun,
  WorkloadType,
} from '../../../../shared/models/run.model';
import { WorkloadPreview, WorkloadSettings } from '../../../../shared/models/workload.model';
import { WorkloadsService } from '../../../../core/services/workloads.service';
import { MixPipe } from '../../../../shared/pipes/mix.pipe';
import { CATEGORY_NAMES, PRESETS } from '../../utils/presets';
import { LoadTermsComponent } from '../load-terms/load-terms.component';
import { MixFieldsComponent, MixForm, totalOfHundred } from '../mix-fields/mix-fields.component';
import { PresetChoiceComponent } from '../preset-choice/preset-choice.component';
import { WorkloadPlanComponent } from '../workload-plan/workload-plan.component';

const WHOLE = Validators.pattern(/^\d+$/);

function count(): FormControl<number | null> {
  return new FormControl<number | null>(null, [Validators.required, Validators.min(1), WHOLE]);
}

/** Empty means automatic. */
function optionalCount(): FormControl<number | null> {
  return new FormControl<number | null>(null, [Validators.min(1), WHOLE]);
}

function mixForm(): MixForm {
  const share = () =>
    new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      Validators.max(100),
      WHOLE,
    ]);
  return new FormGroup(forEachOperation(share), totalOfHundred);
}

function mixOf(group: MixForm): OperationMix {
  const shares = group.getRawValue();
  return forEachOperation((name) => shares[name] ?? 0);
}

/**
 * The workload and its settings. The page asks the backend for the plan of every change, and shows its numbers or its
 * reason for refusing them; the backend decides again at the start.
 */
@Component({
  selector: 'kronos-run-form',
  imports: [
    DecimalPipe,
    LoadTermsComponent,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatRadioModule,
    MixFieldsComponent,
    MixPipe,
    PresetChoiceComponent,
    ReactiveFormsModule,
    WorkloadPlanComponent,
  ],
  templateUrl: './run-form.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RunFormComponent {
  private readonly builder = inject(NonNullableFormBuilder);
  private readonly workloads = inject(WorkloadsService);

  readonly applicationId = input.required<string>();
  /** Why a benchmark cannot start now. */
  readonly obstacle = input<string | null>(null);
  readonly busy = input(false);
  readonly started = output<StartRun>();

  protected readonly names = CATEGORY_NAMES;
  /** "reservations / space reads / deposits", what the numbers of a mix mean. */
  protected readonly operations = OPERATIONS.map(({ counted }) => counted).join(' / ');
  protected readonly preset = signal<Preset>('trial');
  protected readonly category = computed(
    () => PRESETS.find(({ id }) => id === this.preset())!.category,
  );
  protected readonly settings = signal<WorkloadSettings | null>(null);
  protected readonly settingsError = signal<string | null>(null);

  /** The official sustained benchmark: only what may change. */
  protected readonly official = new FormGroup({
    executions: count(),
    preAllocatedVUs: count(),
    maxVUs: count(),
    mix: mixForm(),
  });
  protected readonly custom = new FormGroup({
    shape: new FormControl<WorkloadType>('SUSTAINED', { nonNullable: true }),
    users: count(),
    raceUsers: count(),
    ratePerSecond: count(),
    durationSeconds: count(),
    executions: count(),
    preAllocatedVUs: optionalCount(),
    maxVUs: optionalCount(),
    mix: mixForm(),
  });
  protected readonly balance = this.builder.control<number | null>(null, [
    Validators.min(0.01),
    Validators.max(1_000_000),
  ]);

  private readonly shape = toSignal(this.custom.controls.shape.valueChanges, {
    initialValue: this.custom.controls.shape.value,
  });
  protected readonly race = computed(() => this.preset() === 'custom' && this.shape() === 'RACE');
  private readonly changes = toSignal(
    merge(this.official.valueChanges, this.custom.valueChanges, this.balance.valueChanges).pipe(
      map(() => ({})),
    ),
    { initialValue: {} },
  );
  /** The request as it would be sent, or null while a field is wrong. */
  protected readonly request = computed<{ preset: Preset; options: RunOptions } | null>(() => {
    this.changes();
    const preset = this.preset();
    if (!this.settings() || this.balance.invalid) {
      return null;
    }
    const options: RunOptions = {};
    if (this.balance.value !== null) {
      options.openingBalance = this.balance.value;
    }
    if (preset === 'sustained' || preset === 'full') {
      if (this.official.invalid) {
        return null;
      }
      const value = this.official.getRawValue();
      Object.assign(options, {
        executions: value.executions!,
        preAllocatedVUs: value.preAllocatedVUs!,
        maxVUs: value.maxVUs!,
        mix: mixOf(this.official.controls.mix),
      });
    } else if (preset === 'custom') {
      const controls = this.custom.controls;
      if (this.race()) {
        if (controls.raceUsers.invalid) {
          return null;
        }
        Object.assign(options, { shape: 'RACE', users: controls.raceUsers.value! });
      } else {
        const fields = [
          controls.users,
          controls.ratePerSecond,
          controls.durationSeconds,
          controls.executions,
          controls.preAllocatedVUs,
          controls.maxVUs,
          controls.mix,
        ];
        if (fields.some((field) => field.invalid)) {
          return null;
        }
        Object.assign(options, {
          shape: 'SUSTAINED',
          users: controls.users.value!,
          ratePerSecond: controls.ratePerSecond.value!,
          durationSeconds: controls.durationSeconds.value!,
          executions: controls.executions.value!,
          mix: mixOf(controls.mix),
        });
        if (controls.preAllocatedVUs.value !== null) {
          options.preAllocatedVUs = controls.preAllocatedVUs.value;
        }
        if (controls.maxVUs.value !== null) {
          options.maxVUs = controls.maxVUs.value;
        }
      }
    }
    return { preset, options };
  });

  protected readonly preview = signal<WorkloadPreview | null>(null);
  protected readonly problem = signal<string | null>(null);

  constructor() {
    this.workloads
      .settings()
      .pipe(takeUntilDestroyed())
      .subscribe({
        next: (settings) => {
          this.limit(settings);
          this.restoreRecommended(settings);
          this.custom.patchValue({
            users: settings.custom.users,
            raceUsers: settings.custom.raceUsers,
            ratePerSecond: settings.custom.ratePerSecond,
            durationSeconds: settings.custom.durationSeconds,
            executions: 1,
          });
          this.custom.controls.mix.setValue(settings.custom.mix);
          this.settings.set(settings);
        },
        error: (error: unknown) => this.settingsError.set(toApiError(error).message),
      });
    toObservable(this.request)
      .pipe(
        tap(() => {
          this.preview.set(null);
          this.problem.set(null);
        }),
        debounceTime(250),
        switchMap((request) =>
          request === null
            ? of({ preview: null, problem: this.settings() ? 'Correct the marked fields.' : null })
            : this.workloads.preview(request.preset, request.options).pipe(
                map((preview) => ({ preview, problem: null })),
                catchError((error: unknown) =>
                  of({ preview: null, problem: toApiError(error).message }),
                ),
                startWith({ preview: null, problem: null }),
              ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ preview, problem }) => {
        this.preview.set(preview);
        this.problem.set(problem);
      });
    effect(() => {
      const minimum = this.settings()?.official.minReservePercent ?? 0;
      const reserve = this.official.controls.mix.controls[WITH_MINIMUM];
      reserve.setValidators([
        Validators.required,
        Validators.min(minimum),
        Validators.max(100),
        WHOLE,
      ]);
      reserve.updateValueAndValidity();
    });
  }

  /** Back to the recommended settings of the official sustained benchmark. They are not required. */
  protected restoreRecommended(settings = this.settings()): void {
    if (!settings) {
      return;
    }
    this.official.setValue({
      executions: settings.recommended.executions,
      preAllocatedVUs: settings.recommended.preAllocatedVUs,
      maxVUs: settings.recommended.maxVUs,
      mix: settings.recommended.mix,
    });
  }

  /** The limits of the runner as field limits; the backend checks them again. */
  private limit(settings: WorkloadSettings): void {
    const { limits, official } = settings;
    const upTo = (control: FormControl<number | null>, maximum: number, minimum = 1) => {
      const required = control.hasValidator(Validators.required);
      control.setValidators([
        ...(required ? [Validators.required] : []),
        Validators.min(minimum),
        Validators.max(maximum),
        WHOLE,
      ]);
    };
    upTo(this.official.controls.executions, limits.executions);
    upTo(this.official.controls.preAllocatedVUs, limits.virtualUsers, official.minPreAllocatedVUs);
    upTo(this.official.controls.maxVUs, limits.virtualUsers, official.minPreAllocatedVUs);
    const custom = this.custom.controls;
    upTo(custom.users, limits.users);
    upTo(custom.raceUsers, limits.users);
    upTo(custom.ratePerSecond, limits.ratePerSecond);
    upTo(custom.durationSeconds, limits.durationSeconds);
    upTo(custom.executions, limits.executions);
    upTo(custom.preAllocatedVUs, limits.virtualUsers);
    upTo(custom.maxVUs, limits.virtualUsers);
  }

  protected canStart(): boolean {
    return (
      !this.busy() &&
      this.obstacle() === null &&
      this.request() !== null &&
      this.preview() !== null &&
      this.problem() === null
    );
  }

  protected start(): void {
    const request = this.request();
    if (!this.canStart() || request === null) {
      return;
    }
    this.started.emit({ applicationId: this.applicationId(), ...request });
  }
}
