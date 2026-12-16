import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { switchMap } from 'rxjs';
import { OperationMix } from '../../../../shared/models/run.model';
import { OPERATION_COLOURS } from '../../utils/presets';

export type MixForm = FormGroup<{
  reserve: FormControl<number | null>;
  spaces: FormControl<number | null>;
  deposit: FormControl<number | null>;
}>;

/** The three shares must be filled and give 100 together. The backend checks this again and decides. */
export function totalOfHundred(group: AbstractControl): ValidationErrors | null {
  const { reserve, spaces, deposit } = group.value as Partial<OperationMix>;
  const total = (reserve ?? 0) + (spaces ?? 0) + (deposit ?? 0);
  return total === 100 ? null : { total };
}

const PARTS = [
  { name: 'reserve', label: 'Reservations', colour: OPERATION_COLOURS.reserve },
  { name: 'spaces', label: 'Reading spaces', colour: OPERATION_COLOURS.spaces },
  { name: 'deposit', label: 'Deposits', colour: OPERATION_COLOURS.deposit },
] as const;

/** Single operations, for a custom benchmark that tests only one API. */
const SINGLE: { label: string; mix: OperationMix }[] = [
  { label: 'Reservations only', mix: { reserve: 100, spaces: 0, deposit: 0 } },
  { label: 'Reading spaces only', mix: { reserve: 0, spaces: 100, deposit: 0 } },
  { label: 'Deposits only', mix: { reserve: 0, spaces: 0, deposit: 100 } },
];

/** What the users do, in percent of the measured operations. */
@Component({
  selector: 'kronos-mix-fields',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, ReactiveFormsModule],
  templateUrl: './mix-fields.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MixFieldsComponent {
  readonly group = input.required<MixForm>();
  /** The smallest share of reservations that the preset requires, or null. */
  readonly minReserve = input<number | null>(null);
  /** Whether to offer the single operations. */
  readonly single = input(false);

  protected readonly parts = PARTS;
  protected readonly singles = SINGLE;
  private readonly value = toSignal(
    toObservable(this.group).pipe(switchMap((group) => group.valueChanges)),
  );
  protected readonly total = computed(() => {
    this.value();
    const { reserve, spaces, deposit } = this.group().value;
    return (reserve ?? 0) + (spaces ?? 0) + (deposit ?? 0);
  });
  protected readonly shares = computed(() => {
    this.value();
    const value = this.group().value;
    return PARTS.map((part) => ({ ...part, share: Math.max(0, value[part.name] ?? 0) }));
  });

  protected use(mix: OperationMix): void {
    this.group().setValue(mix);
    this.group().markAsDirty();
  }
}
