import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { JsonEditorComponent } from '~/shared/components/json-editor/json-editor.component';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { readValues, showValues } from '~/features/application/utils/allowed-values';
import {
  fieldName,
  fieldsIn,
  firstItem,
  listsIn,
  shortText,
} from '~/features/application/utils/answer-fields';
import {
  getAt,
  isObject,
  parseForDisplay,
  pathOf,
} from '~/features/application/utils/json-document';
import { hidesValue, maskedJson, suggestField } from '~/features/application/utils/suggestions';
import { JsonSummaryComponent } from '~/shared/components/json-summary/json-summary.component';
import { ConditionsComponent } from '../conditions/conditions.component';
import { DecisionListComponent, RESPONSE_COLUMNS } from '../decision-list/decision-list.component';
import { DecisionRowComponent } from '../decision-row/decision-row.component';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';
import { sampleName } from '../response-cases/response-cases.component';

const BOARD = ['operations', 'spaces', 'board'];
const SAMPLE = sampleName('spaces', 'SUCCESS');

/**
 * How Kronos reads the response of "View the spaces": the list, the space ID in each item, and what marks a reserved
 * space. After the test, Kronos compares this with the stored reservations.
 */
@Component({
  selector: 'kronos-spaces-board',
  imports: [
    ConditionsComponent,
    DecisionListComponent,
    DecisionRowComponent,
    JsonEditorComponent,
    JsonSummaryComponent,
    MatButtonModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    PointerFieldComponent,
  ],
  templateUrl: './spaces-board.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class SpacesBoardComponent {
  protected readonly store = inject(ConfigurationStore);

  protected readonly columns = RESPONSE_COLUMNS;
  protected readonly text = computed(() => this.store.caseSamples()[SAMPLE] ?? '');
  private readonly example = computed(() => parseForDisplay(this.text()));
  protected readonly wrong = computed(
    () => this.text().trim() !== '' && this.example() === undefined,
  );
  private readonly editingExample = signal(false);
  protected readonly showEditor = computed(
    () => this.editingExample() || this.text().trim() === '' || this.wrong(),
  );
  protected readonly masked = computed(() => maskedJson(this.text()));

  protected readonly items = computed(() => this.store.textAt([...BOARD, 'items']));
  protected readonly spaceId = computed(() => this.store.textAt([...BOARD, 'spaceId']));
  protected readonly lists = computed(() =>
    listsIn(this.example()).filter(({ value }) => Array.isArray(value) && isObject(value[0])),
  );
  protected readonly itemFields = computed(() =>
    fieldsIn(firstItem(this.example(), this.items())).filter(({ pointer }) => pointer !== ''),
  );
  protected readonly reservedWhen = computed(() => {
    const value = this.store.valueAt([...BOARD, 'reservedWhen']);
    return isObject(value) ? Object.entries(value) : [];
  });

  protected readonly listRow = computed(() => {
    const items = this.items();
    const suggestion = items === '' ? suggestField('spaces', this.lists()) : null;
    const list = getAt(this.example(), pathOf(items || (suggestion?.value ?? '')));
    return {
      decided: items === '' ? null : fieldName(items),
      suggestion,
      label: suggestion ? fieldName(suggestion.value) : null,
      example: Array.isArray(list) ? shortText(list) : '',
      problem: this.store.issueAt([...BOARD, 'items']),
    };
  });
  protected readonly idRow = computed(() => {
    const pointer = this.spaceId();
    const suggestion =
      pointer === '' && this.items() !== '' ? suggestField('spaceId', this.itemFields()) : null;
    const chosen = pointer || suggestion?.value || '';
    const value = this.itemFields().find((field) => field.pointer === chosen)?.value;
    return {
      decided: pointer === '' ? null : fieldName(pointer),
      suggestion,
      label: suggestion ? fieldName(suggestion.value) : null,
      example: chosen && !hidesValue(chosen) ? shortText(value) : '',
      problem: this.store.issueAt([...BOARD, 'spaceId']),
      waitsFor: this.items() === '' ? 'Choose the list first' : null,
    };
  });
  protected readonly reservedRow = computed(() => {
    const conditions = this.reservedWhen();
    return {
      decided:
        conditions.length === 0
          ? null
          : conditions
              .map(([pointer, allowed]) => `${fieldName(pointer)} is ${showValues(allowed)}`)
              .join(', '),
      problem: this.store.issueAt([...BOARD, 'reservedWhen']),
      waitsFor: this.items() === '' ? 'Choose the list first' : null,
    };
  });

  /** The field that is being chosen for "reserved", and the values in the example. */
  protected readonly reservedField = linkedSignal(() => this.reservedWhen()[0]?.[0] ?? '');
  protected readonly seenValues = computed(() => {
    const field = this.reservedField();
    const list = getAt(this.example(), pathOf(this.items()));
    if (!Array.isArray(list) || field === '') {
      return '';
    }
    const values = [...new Set(list.map((item) => JSON.stringify(getAt(item, pathOf(field)))))];
    return values.filter((value) => value !== undefined).join(', ');
  });

  protected setExample(text: string): void {
    this.store.setCaseSample(SAMPLE, text);
  }

  protected editExample(editing: boolean): void {
    this.editingExample.set(editing);
  }

  protected setList(pointer: string): void {
    this.store.setText([...BOARD, 'items'], pointer);
  }

  protected setSpaceId(pointer: string): void {
    this.store.setText([...BOARD, 'spaceId'], pointer);
  }

  /** One condition for a reserved space. Further conditions are in "More conditions". */
  protected useReserved(values: string): void {
    const field = this.reservedField();
    if (field === '' || values.trim() === '') {
      return;
    }
    this.store.set([...BOARD, 'reservedWhen'], { [field]: readValues(values) });
  }

  protected readonly BOARD = BOARD;
}
