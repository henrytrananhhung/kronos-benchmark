import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { JsonEditorComponent } from '~/shared/components/json-editor/json-editor.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { OperationName } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { showValues } from '~/features/application/utils/allowed-values';
import { fieldName, fieldsIn, shortText } from '~/features/application/utils/answer-fields';
import {
  isObject,
  JsonObject,
  JsonPath,
  JsonValue,
  parseForDisplay,
  toPointer,
} from '~/features/application/utils/json-document';
import {
  caseIndex,
  CASES,
  casesOf,
  describeRule,
  meaningOf,
  missingCases,
  moveBefore,
  NEEDS,
  removeCase,
  ResponseCase,
  shadowedBy,
  statuses,
  writeCase,
} from '~/features/application/utils/response-cases';
import { hidesValue, maskedJson } from '~/features/application/utils/suggestions';
import { JsonSummaryComponent } from '~/shared/components/json-summary/json-summary.component';
import { OutcomeRulesComponent } from '../outcome-rules/outcome-rules.component';

/** The name of the example of one case in the tab. */
export function sampleName(operation: OperationName, meaning: string): string {
  return `${operation}:${meaning}`;
}

/**
 * What the responses of one API mean, case by case: "Reserved", "Space already taken". Each case is a rule of the
 * configuration with status codes and fields. The full list of rules, with their order, stays available below.
 */
@Component({
  selector: 'kronos-response-cases',
  imports: [
    JsonEditorComponent,
    JsonSummaryComponent,
    MatButtonModule,
    MatCheckboxModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    OutcomeRulesComponent,
    RouterLink,
  ],
  templateUrl: './response-cases.component.html',
  styleUrl: './response-cases.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class ResponseCasesComponent {
  private readonly store = inject(ConfigurationStore);

  readonly operation = input.required<OperationName>();

  private readonly path = computed<JsonPath>(() => ['operations', this.operation(), 'outcomes']);
  private readonly rules = computed(() => {
    const value = this.store.valueAt(this.path());
    return Array.isArray(value) ? value : [];
  });

  /** The case that is open. At first the first required case that is not described. */
  protected readonly opened = linkedSignal<OperationName, string | null>({
    source: this.operation,
    computation: (operation) =>
      untracked(() => missingCases(operation, this.rules())[0]?.meaning ?? null),
  });
  /** Examples that are being edited, by case. */
  private readonly editing = signal<Record<string, boolean>>({});

  readonly cards = computed(() => {
    const rules = this.rules();
    return casesOf(this.operation(), rules)
      .filter(
        ({ need, meaning }) =>
          need !== 'optional' || caseIndex(rules, meaning) >= 0 || this.opened() === meaning,
      )
      .map((kind) => this.card(kind, rules));
  });
  /** Rare cases that can be added. */
  protected readonly more = computed(() =>
    casesOf(this.operation(), this.rules()).filter(
      ({ need, meaning }) =>
        need === 'optional' && caseIndex(this.rules(), meaning) < 0 && this.opened() !== meaning,
    ),
  );
  /** Fields of all pasted examples, for the full list of rules. */
  protected readonly allFields = computed(() =>
    CASES[this.operation()].flatMap(({ meaning }) => fieldsIn(this.example(meaning))),
  );
  protected readonly others = computed(() => {
    const known = CASES[this.operation()].map(({ meaning }) => meaning);
    return this.rules().filter((rule) => !known.includes(meaningOf(rule))).length;
  });
  /** Only errors: a missing recommended case is already marked on its card. */
  protected readonly problem = computed(() => {
    const location = toPointer(this.path());
    const issue = this.store
      .issues()
      .find((candidate) => candidate.location === location && candidate.severity === 'ERROR');
    return issue ? [issue.message, issue.hint].filter(Boolean).join('. ') : null;
  });

  protected toggle(meaning: string): void {
    this.opened.update((open) => (open === meaning ? null : meaning));
  }

  protected add(meaning: string): void {
    this.opened.set(meaning);
  }

  protected changeStatus(card: Card, field: HTMLInputElement): void {
    const codes = [...new Set((field.value.match(/\d{3}/g) ?? []).map(Number))];
    if (codes.length === 0) {
      field.value = card.status;
      return;
    }
    this.write(writeCase(this.rules(), card.meaning, codes, card.where));
  }

  /** A field of the example identifies the case, with the value of the example. */
  protected toggleField(card: Card, pointer: string, value: JsonValue, used: boolean): void {
    const { [pointer]: _, ...others } = card.where;
    this.write(
      writeCase(
        this.rules(),
        card.meaning,
        card.codes,
        used ? { ...others, [pointer]: value } : others,
      ),
    );
  }

  protected removeCondition(card: Card, pointer: string): void {
    const { [pointer]: _, ...others } = card.where;
    this.write(writeCase(this.rules(), card.meaning, card.codes, others));
  }

  protected remove(card: Card): void {
    this.write(removeCase(this.rules(), card.meaning));
    this.opened.set(null);
  }

  protected checkFirst(card: Card): void {
    if (card.shadow) {
      this.write(moveBefore(this.rules(), card.index, card.shadow.index));
    }
  }

  protected setExample(meaning: string, text: string): void {
    this.store.setCaseSample(sampleName(this.operation(), meaning), text);
  }

  protected editExample(meaning: string, editing: boolean): void {
    this.editing.update((all) => ({ ...all, [meaning]: editing }));
  }

  private write(rules: JsonValue[]): void {
    this.store.set(this.path(), rules);
  }

  private example(meaning: string): JsonValue | undefined {
    return parseForDisplay(this.store.caseSamples()[sampleName(this.operation(), meaning)] ?? '');
  }

  private card(kind: ResponseCase, rules: JsonValue[]) {
    const index = caseIndex(rules, kind.meaning);
    const rule: JsonObject = index >= 0 && isObject(rules[index]) ? rules[index] : {};
    const where = isObject(rule['where']) ? rule['where'] : {};
    const headers = isObject(rule['whereHeader']) ? rule['whereHeader'] : {};
    const text = this.store.caseSamples()[sampleName(this.operation(), kind.meaning)] ?? '';
    const example = parseForDisplay(text);
    const fields = isObject(example) || Array.isArray(example) ? fieldsIn(example) : [];
    const shadowIndex = index >= 0 ? shadowedBy(rules, index) : -1;
    const rulePath = [...this.path(), String(index)];
    const problem =
      index >= 0
        ? ['', 'status', 'as', 'reason']
            .map((name) => this.store.issueAt(name ? [...rulePath, name] : rulePath))
            .find(Boolean)
        : null;
    return {
      ...kind,
      needLabel: NEEDS[kind.need],
      index,
      described: index >= 0,
      codes: statuses(rule),
      status: statuses(rule).join(', '),
      where,
      summary: index >= 0 ? describeRule(rule) : 'Not described yet',
      sameCase: rules.filter((other) => meaningOf(other) === kind.meaning).length - 1,
      text,
      exampleProblem: text.trim() !== '' && example === undefined,
      showEditor:
        this.editing()[kind.meaning] === true || text.trim() === '' || example === undefined,
      masked: maskedJson(text),
      fields: fields.map(({ pointer, value }) => ({
        pointer,
        value,
        name: fieldName(pointer),
        shown: hidesValue(pointer) ? '•••' : shortText(value),
        used: pointer in where,
        // A condition on a list or a group would compare the whole of it.
        usable: !isObject(value) && !Array.isArray(value),
      })),
      otherConditions: Object.entries(where)
        .filter(([pointer]) => !fields.some((field) => field.pointer === pointer))
        .map(([pointer, allowed]) => ({
          pointer,
          text: `${fieldName(pointer)} is ${showValues(allowed)}`,
        })),
      headerConditions: Object.entries(headers).map(
        ([name, allowed]) => `header ${name} is ${showValues(allowed)}`,
      ),
      shadow:
        shadowIndex >= 0 ? { index: shadowIndex, label: this.labelOf(rules[shadowIndex]) } : null,
      problem,
    };
  }

  private labelOf(rule: JsonValue): string {
    const meaning = meaningOf(rule);
    return CASES[this.operation()].find((kind) => kind.meaning === meaning)?.label ?? meaning;
  }
}

type Card = ReturnType<ResponseCasesComponent['cards']>[number];
