import { DecimalPipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Preset, RunOptions, StartRun } from '../../../../shared/models/run.model';
import { WORKLOAD_SHARES } from '../../utils/presets';
import { PresetChoiceComponent } from '../preset-choice/preset-choice.component';

type OptionName = keyof RunOptions;

const FOR_TRIAL: OptionName[] = ['users', 'ratePerSecond', 'durationSeconds'];

/** The workload and its settings. Only what differs from the default is sent. */
@Component({
  selector: 'kronos-run-form',
  imports: [
    DecimalPipe,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    PresetChoiceComponent,
    ReactiveFormsModule,
  ],
  templateUrl: './run-form.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class RunFormComponent {
  private readonly builder = inject(NonNullableFormBuilder);

  readonly applicationId = input.required<string>();
  /** Why a benchmark cannot start now. */
  readonly obstacle = input<string | null>(null);
  readonly busy = input(false);
  readonly started = output<StartRun>();

  protected readonly shares = WORKLOAD_SHARES;
  protected readonly preset = signal<Preset>('trial');
  /** The limits are the ones of the backend, which checks them again. */
  protected readonly form = this.builder.group({
    users: [50, [Validators.required, Validators.min(1), Validators.max(5_000)]],
    ratePerSecond: [20, [Validators.required, Validators.min(1), Validators.max(1_500)]],
    durationSeconds: [15, [Validators.required, Validators.min(1), Validators.max(600)]],
    maxVUs: [null as number | null, [Validators.min(1), Validators.max(10_000)]],
    openingBalance: [null as number | null, [Validators.min(0.01), Validators.max(1_000_000)]],
  });

  private readonly values = toSignal(this.form.valueChanges.pipe(takeUntilDestroyed()), {
    initialValue: this.form.getRawValue(),
  });
  protected readonly operations = computed(
    () => (this.values().ratePerSecond ?? 0) * (this.values().durationSeconds ?? 0),
  );

  protected isUsed(option: OptionName): boolean {
    const preset = this.preset();
    return (
      preset === 'trial' ||
      (!FOR_TRIAL.includes(option) && !(preset === 'race' && option === 'maxVUs'))
    );
  }

  protected canStart(): boolean {
    const names = Object.keys(this.form.controls) as OptionName[];
    return (
      !this.busy() &&
      this.obstacle() === null &&
      names.every((name) => !this.isUsed(name) || this.form.controls[name].valid)
    );
  }

  protected start(): void {
    if (!this.canStart()) {
      return;
    }
    const options = Object.fromEntries(
      Object.entries(this.form.getRawValue()).filter(
        ([name, value]) => value !== null && this.isUsed(name as OptionName),
      ),
    ) as RunOptions;
    this.started.emit({ applicationId: this.applicationId(), preset: this.preset(), options });
  }
}
