import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { OperationName, operationOf, REFUSAL_REASONS } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { AnswerField } from '~/features/application/utils/answer-fields';
import {
  isObject,
  JsonObject,
  JsonPath,
  JsonValue,
} from '~/features/application/utils/json-document';
import { successLabel } from '~/features/application/utils/response-cases';
import { ConditionsComponent } from '../conditions/conditions.component';

interface Meaning {
  value: string;
  label: string;
}

const REFUSALS: Meaning[] = REFUSAL_REASONS.map(({ reason, rule }) => ({
  value: `REJECTED:${reason}`,
  label: rule,
}));

/** Says what the answers of the application mean. The first rule that fits decides. */
@Component({
  selector: 'kronos-outcome-rules',
  imports: [
    ConditionsComponent,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
  ],
  templateUrl: './outcome-rules.component.html',
  styleUrl: './outcome-rules.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class OutcomeRulesComponent {
  private readonly store = inject(ConfigurationStore);

  readonly operation = input.required<OperationName>();
  /** Fields of a sample answer. */
  readonly fields = input<AnswerField[]>([]);

  private readonly path = computed<JsonPath>(() => ['operations', this.operation(), 'outcomes']);
  private readonly list = computed(() => {
    const value = this.store.valueAt(this.path());
    return Array.isArray(value) ? value : [];
  });

  protected readonly meanings = computed<Meaning[]>(() => [
    { value: 'SUCCESS', label: successLabel(this.operation()) },
    // An operation that only reads is neither refused for a business reason nor finished later.
    ...(operationOf(this.operation()).record === null
      ? []
      : [{ value: 'PENDING', label: 'Accepted, the final result follows later' }, ...REFUSALS]),
    { value: 'CAPACITY_ERROR', label: 'Too much load' },
  ]);

  protected readonly rules = computed(() =>
    this.list().map((value, index) => {
      const rule: JsonObject = isObject(value) ? value : {};
      const path = [...this.path(), String(index)];
      const status = Array.isArray(rule['status']) ? rule['status'] : [];
      return {
        path,
        statuses: status.join(', '),
        meaning: [rule['as'], rule['reason']].filter(Boolean).join(':'),
        conditions: [...path, 'where'],
        headerConditions: [...path, 'whereHeader'],
        problem: ['', 'status', 'as', 'reason']
          .map((name) => this.store.issueAt(name ? [...path, name] : path))
          .find(Boolean),
      };
    }),
  );
  protected readonly problem = computed(() => this.store.issueAt(this.path()));

  protected changeStatuses(path: JsonPath, field: HTMLInputElement, old: string): void {
    const codes = [...new Set((field.value.match(/\d+/g) ?? []).map(Number))];
    if (codes.length === 0) {
      field.value = old;
    } else {
      this.store.set([...path, 'status'], codes);
      field.value = codes.join(', ');
    }
  }

  protected changeMeaning(path: JsonPath, meaning: string): void {
    const [as, reason] = meaning.split(':');
    const rule = this.store.valueAt(path);
    const { reason: _, ...others } = isObject(rule) ? rule : {};
    this.store.set(path, reason ? { ...others, as, reason } : { ...others, as });
  }

  protected move(index: number, by: number): void {
    const list = [...this.list()];
    list.splice(index + by, 0, ...list.splice(index, 1));
    this.store.set(this.path(), list);
  }

  protected remove(index: number): void {
    this.store.remove([...this.path(), String(index)]);
  }

  protected add(): void {
    const rule: JsonValue = { as: 'SUCCESS', status: [200] };
    this.store.set(this.path(), [...this.list(), rule]);
  }
}
