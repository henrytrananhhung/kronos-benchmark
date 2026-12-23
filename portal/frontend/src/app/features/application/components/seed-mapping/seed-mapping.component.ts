import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatExpansionModule } from '@angular/material/expansion';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import {
  AnswerField,
  fieldName,
  fieldsIn,
  firstItem,
  listsIn,
  shortText,
} from '~/features/application/utils/answer-fields';
import { JsonPath, JsonValue } from '~/features/application/utils/json-document';
import { mappedValue } from '~/features/application/utils/kronos-values';
import {
  hidesValue,
  SeedValue,
  suggestField,
  Suggestion,
  withoutSecrets,
} from '~/features/application/utils/suggestions';
import { DecisionListComponent, RESPONSE_COLUMNS } from '../decision-list/decision-list.component';
import { DecisionRowComponent } from '../decision-row/decision-row.component';
import { ExtraFieldsComponent } from '../extra-fields/extra-fields.component';
import { LoginChoiceComponent, LoginHeader } from '../login-choice/login-choice.component';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';

interface Row {
  name: string;
  detail: string;
  path: JsonPath;
  pointer: string;
  decided: string | null;
  /** The value of the chosen or suggested field in the pasted response. */
  example: string;
  fields: AnswerField[];
  suggestion: Suggestion | null;
  question: string;
  problem: string | null;
  waitsFor: string | null;
}

/** Where the values of a group are searched in the pasted answer. */
interface Source {
  /** Undefined when nothing is pasted, or when the list is not chosen yet. */
  value: JsonValue | undefined;
  fields: AnswerField[];
  waitsFor: string | null;
}

const RESPONSE = ['seed', 'response'];
const HEADERS = [...RESPONSE, 'users', 'headers'];

/**
 * Asks which field of the seed response holds each required value. A suggestion is only a button: nothing is used
 * without a click.
 */
@Component({
  selector: 'kronos-seed-mapping',
  imports: [
    DecisionListComponent,
    DecisionRowComponent,
    ExtraFieldsComponent,
    LoginChoiceComponent,
    MatButtonModule,
    MatExpansionModule,
    NgTemplateOutlet,
    PointerFieldComponent,
  ],
  templateUrl: './seed-mapping.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-5' },
})
export class SeedMappingComponent {
  protected readonly store = inject(ConfigurationStore);

  /** Invented values never lead to a suggestion. */
  private readonly answer = computed(() =>
    this.store.illustrative() ? undefined : this.store.seedAnswer(),
  );
  private readonly user = computed(() =>
    firstItem(this.answer(), this.store.mapping().users.items),
  );
  private readonly space = computed(() =>
    firstItem(this.answer(), this.store.mapping().spaces.items),
  );
  protected readonly userFields = computed(() => fieldsIn(this.user()));
  protected readonly shownUserFields = computed(() =>
    withoutSecrets(
      this.userFields(),
      this.logins().map(({ path }) => path),
    ),
  );
  protected readonly spaceFields = computed(() => fieldsIn(this.space()));

  protected readonly logins = computed(() =>
    Object.entries(this.store.mapping().users.headers).map(([name, { path, prefix }]) => ({
      name,
      path,
      decided: `${name}${prefix ? `: ${prefix.trim()} +` : ' ='} ${fieldName(path)}`,
      problem:
        this.store.issueAt([...HEADERS, name]) ??
        this.store.issueAt([...HEADERS, name, 'path']) ??
        this.notFound(this.user(), path),
    })),
  );
  protected readonly loginWaitsFor = computed(() => this.usersSource().waitsFor);

  private readonly usersSource = computed<Source>(() => ({
    value: this.user(),
    fields: this.shownUserFields(),
    waitsFor: this.isDecided(['users', 'items']) ? null : 'First choose the list of users',
  }));

  protected readonly userRows = computed(() => {
    const lists = this.lists('spaces');
    const source = this.usersSource();
    return [
      this.row('users', 'List of users', 'one entry for each user', ['users', 'items'], lists),
      this.row('userId', 'User ID', 'the same as in your audit', ['users', 'userId'], source),
      this.row(
        'initialBalance',
        'Opening balance',
        'money of the user before the test',
        ['users', 'data', 'initialBalance'],
        source,
      ),
    ];
  });

  protected readonly spaceRows = computed(() => {
    const source: Source = {
      value: this.space(),
      fields: this.spaceFields(),
      waitsFor: this.isDecided(['spaces', 'items']) ? null : 'First choose the list of spaces',
    };
    const lists = this.lists('users');
    return [
      this.row('spaces', 'List of spaces', 'one entry for each space', ['spaces', 'items'], lists),
      this.row('spaceId', 'Space ID', 'what your APIs expect', ['spaces', 'spaceId'], source),
      this.row('number', 'Space number', '1 to 80, each once', ['spaces', 'number'], source),
    ];
  });

  protected readonly bookingRows = computed(() => {
    const source: Source = {
      value: this.answer(),
      // Fields inside a list belong to a user or a space.
      fields: fieldsIn(this.answer()).filter((field) => !/\/0(\/|$)/.test(field.pointer)),
      waitsFor: null,
    };
    return [
      this.row('open', 'Booking is open', 'true or false', ['booking', 'open'], source),
      this.row('date', 'Booking date', 'the day that is reserved', ['booking', 'date'], source),
      this.row('price', 'Price of a reservation', '', ['booking', 'price'], source),
      ...(this.store.needsLogin()
        ? [
            this.row(
              'credentialsExpireAt',
              'Logins are valid until',
              'later than the end of the test',
              ['credentialsExpireAt'],
              source,
            ),
          ]
        : []),
    ];
  });

  protected readonly extraUserFields = computed(() =>
    Object.entries(this.store.mapping().users.data)
      .filter(([name]) => name !== 'initialBalance')
      .map(([name, pointer]) => `${name} = ${fieldName(pointer)}`),
  );
  protected readonly extraSpaceFields = computed(() =>
    Object.entries(this.store.mapping().spaces.data).map(
      ([name, pointer]) => `${name} = ${fieldName(pointer)}`,
    ),
  );

  protected connect(row: Row, pointer: string): void {
    this.store.setText(row.path, pointer);
  }

  /** @param old name of the header that is replaced, or null for another one */
  protected useLogin(old: string | null, { name, path, prefix }: LoginHeader): void {
    const entry: [string, JsonValue] = [name, prefix ? { path, prefix } : { path }];
    const others = Object.entries(this.store.mapping().users.headers)
      .filter(([other]) => other !== name && other !== old)
      .map(([other, source]): [string, JsonValue] => [
        other,
        source.prefix ? { ...source } : { path: source.path },
      ]);
    this.store.set(HEADERS, Object.fromEntries([...others, entry]));
  }

  protected removeLogin(name: string): void {
    this.store.remove([...HEADERS, name]);
  }

  /** The lists of the answer without the one that is already used for something else. */
  private lists(other: 'users' | 'spaces'): Source {
    const used = this.store.mapping()[other].items;
    return {
      value: this.answer(),
      fields: listsIn(this.answer()).filter((list) => used === '' || list.pointer !== used),
      waitsFor: null,
    };
  }

  private isDecided(path: string[]): boolean {
    return this.store.valueAt([...RESPONSE, ...path]) !== undefined;
  }

  private row(value: SeedValue, name: string, detail: string, path: string[], source: Source): Row {
    const pointer = this.store.textAt([...RESPONSE, ...path]);
    const decided = this.isDecided(path);
    const suggestion = suggestField(value, source.fields);
    const shown = decided ? pointer : suggestion?.value;
    return {
      name,
      detail,
      path: [...RESPONSE, ...path],
      pointer,
      decided: decided ? fieldName(pointer) || 'The whole answer' : null,
      example:
        shown === undefined || source.waitsFor !== null
          ? ''
          : hidesValue(shown)
            ? '•••'
            : shortText(mappedValue(source.value, shown)),
      fields: source.fields,
      suggestion,
      question: this.question(value, source),
      problem:
        this.store.issueAt([...RESPONSE, ...path]) ??
        (decided ? this.notFound(source.value, pointer) : null),
      waitsFor: source.waitsFor,
    };
  }

  private question(value: SeedValue, { fields }: Source): string {
    if (this.answer() === undefined) {
      return 'Paste a response body above and choose from its fields, or type the name of the field.';
    }
    const numbers = fields.filter((field) => typeof field.value === 'number');
    const same = numbers.filter((field) => field.value === numbers[0].value);
    return (value === 'spaceId' || value === 'number') && same.length > 1
      ? `${same.map((field) => `“${fieldName(field.pointer)}”`).join(' and ')} are both ${String(numbers[0].value)}. Only you know which one this is.`
      : 'Which field is it?';
  }

  private notFound(value: JsonValue | undefined, pointer: string): string | null {
    return this.answer() !== undefined && mappedValue(value, pointer) === undefined
      ? 'This field is not in the response body that you pasted.'
      : null;
  }

  protected readonly fieldName = fieldName;
  protected readonly columns = RESPONSE_COLUMNS;
}
