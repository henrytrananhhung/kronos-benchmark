import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { readValues, showValues } from '~/features/application/utils/allowed-values';
import { AnswerField } from '~/features/application/utils/answer-fields';
import { freeName, isObject, JsonPath } from '~/features/application/utils/json-document';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';

/** Conditions on fields or headers of an answer: a place and the values it may have. */
@Component({
  selector: 'kronos-conditions',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, PointerFieldComponent],
  templateUrl: './conditions.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ConditionsComponent {
  private readonly store = inject(ConfigurationStore);

  readonly path = input.required<JsonPath>();
  readonly fields = input<AnswerField[]>([]);
  readonly header = input(false);
  /** Words in front of every condition. */
  readonly before = input.required<string>();
  readonly noun = input.required<string>();

  protected readonly conditions = computed(() => {
    const value = this.store.valueAt(this.path());
    return Object.entries(isObject(value) ? value : {}).map(([place, allowed]) => ({
      place,
      path: [...this.path(), place],
      values: showValues(allowed),
    }));
  });

  protected changePlace(path: JsonPath, place: string): void {
    if (!this.conditions().some((condition) => condition.place === place)) {
      this.store.rename(path, place);
    }
  }

  protected changeValues(path: JsonPath, text: string): void {
    this.store.set(path, readValues(text));
  }

  protected remove(path: JsonPath): void {
    this.store.remove(path, true);
  }

  /** Never takes a place that has a condition already, because that would replace it. */
  protected add(): void {
    const used = this.conditions().map((condition) => condition.place);
    const free = this.fields().find((field) => !used.includes(field.pointer));
    const name = freeName(this.header() ? 'X-Result' : '/code', used);
    if (free && !this.header()) {
      this.store.set([...this.path(), free.pointer], free.value);
    } else {
      this.store.set([...this.path(), name], 'OK');
    }
  }
}
