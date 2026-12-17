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
import {
  forEachOperation,
  OperationName,
  OPERATIONS,
  WITH_MINIMUM,
} from '../../../../shared/models/operations';
import { OperationMix } from '../../../../shared/models/run.model';

export type MixForm = FormGroup<Record<OperationName, FormControl<number | null>>>;

function sum(shares: MixForm['value']): number {
  return Object.values(shares).reduce<number>((total, share) => total + (share ?? 0), 0);
}

/** All shares must be filled and give 100 together. The backend checks this again and decides. */
export function totalOfHundred(group: AbstractControl): ValidationErrors | null {
  const total = sum(group.value as MixForm['value']);
  return total === 100 ? null : { total };
}

/** Single operations, for a custom benchmark that tests only one API. */
const SINGLE: { label: string; mix: OperationMix }[] = OPERATIONS.map(({ name, plural }) => ({
  label: `${plural} only`,
  mix: forEachOperation((other) => (other === name ? 100 : 0)),
}));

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

  protected readonly parts = OPERATIONS;
  protected readonly withMinimum = WITH_MINIMUM;
  protected readonly singles = SINGLE;
  private readonly value = toSignal(
    toObservable(this.group).pipe(switchMap((group) => group.valueChanges)),
  );
  protected readonly total = computed(() => {
    this.value();
    return sum(this.group().value);
  });
  protected readonly shares = computed(() => {
    this.value();
    const value = this.group().value;
    return OPERATIONS.map(({ name, colour }) => ({
      name,
      colour,
      share: Math.max(0, value[name] ?? 0),
    }));
  });

  protected use(mix: OperationMix): void {
    this.group().setValue(mix);
    this.group().markAsDirty();
  }
}
