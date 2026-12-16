import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { ConfigurationStore } from '../../services/configuration.store';
import {
  AnswerField,
  fieldName,
  fieldsIn,
  firstItem,
  listsIn,
  shortText,
} from '../../utils/answer-fields';
import { freeName, JsonPath, JsonValue, pathOf } from '../../utils/json-document';
import { mappedValue, OPERATIONS } from '../../utils/kronos-values';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';

interface Row {
  label: string;
  path: JsonPath;
  pointer: string;
  fields: AnswerField[];
  found: string;
  missing: boolean;
  usedFor: string[];
  /** Name of a value that the participant added. It can be renamed and removed. */
  key: string | null;
}

interface Group {
  title: string;
  explanation: string;
  rows: Row[];
  /** Where more values can be added. */
  data: JsonPath | null;
  addable: AnswerField[];
}

const RESPONSE = ['seed', 'response'];

/** Connects the fields of the seed answer with the values that Kronos works with. */
@Component({
  selector: 'kronos-seed-mapping',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatMenuModule,
    PointerFieldComponent,
  ],
  templateUrl: './seed-mapping.component.html',
  styleUrl: './seed-mapping.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class SeedMappingComponent {
  private readonly store = inject(ConfigurationStore);

  /** The standard format is fixed, so it is only shown. */
  protected readonly editable = this.store.customAnswer;

  private readonly answer = this.store.seedAnswer;
  private readonly user = computed(() =>
    firstItem(this.answer(), this.store.mapping().users.items),
  );
  private readonly space = computed(() =>
    firstItem(this.answer(), this.store.mapping().spaces.items),
  );

  protected readonly groups = computed<Group[]>(() => {
    const { booking, spaces, users, credentialsExpireAt } = this.store.mapping();
    const answer = this.answer();
    const values = fieldsIn(answer).filter((field) => !/\/0(\/|$)/.test(field.pointer));
    const lists = listsIn(answer);
    const whole = (label: string, path: string[], pointer: string, usedFor: string[]) =>
      this.row(label, path, pointer, answer, values, usedFor);
    const inUser = (label: string, path: string[], pointer: string, usedFor: string[]) =>
      this.row(label, ['users', ...path], pointer, this.user(), fieldsIn(this.user()), usedFor);
    const inSpace = (label: string, path: string[], pointer: string, usedFor: string[]) =>
      this.row(label, ['spaces', ...path], pointer, this.space(), fieldsIn(this.space()), usedFor);

    return [
      {
        title: 'Test users',
        explanation: 'First choose the list of users. The other fields are inside one user.',
        rows: [
          this.row('List of users', ['users', 'items'], users.items, answer, lists, []),
          inUser('User ID', ['userId'], users.userId, [
            'Audit comparison',
            ...this.uses('user.userId'),
          ]),
          inUser(
            'Opening balance',
            ['data', 'initialBalance'],
            users.data['initialBalance'] ?? '',
            ['Balance check', ...this.uses('user.data.initialBalance')],
          ),
          ...Object.entries(users.data)
            .filter(([key]) => key !== 'initialBalance')
            .map(([key, pointer]) => ({
              ...inUser(key, ['data', key], pointer, this.uses(`user.data.${key}`)),
              key,
            })),
        ],
        data: ['users', 'data'],
        addable: unused(fieldsIn(this.user()), [
          users.userId,
          ...Object.values(users.data),
          ...Object.values(users.headers).map((header) => header.path),
        ]),
      },
      {
        title: 'Parking spaces',
        explanation: 'First choose the list of spaces. The other fields are inside one space.',
        rows: [
          this.row('List of spaces', ['spaces', 'items'], spaces.items, answer, lists, []),
          inSpace('Space ID', ['spaceId'], spaces.spaceId, [
            'Audit comparison',
            ...this.uses('space.spaceId'),
          ]),
          inSpace('Space number (1 to 80)', ['number'], spaces.number, this.uses('space.number')),
          ...Object.entries(spaces.data).map(([key, pointer]) => ({
            ...inSpace(key, ['data', key], pointer, this.uses(`space.data.${key}`)),
            key,
          })),
        ],
        data: ['spaces', 'data'],
        addable: unused(fieldsIn(this.space()), [
          spaces.spaceId,
          spaces.number,
          ...Object.values(spaces.data),
        ]),
      },
      {
        title: 'Booking',
        explanation: 'Facts about the test day that Kronos needs before it starts.',
        rows: [
          whole('Booking is open (true or false)', ['booking', 'open'], booking.open, [
            'Must be true before the start',
          ]),
          whole('Booking date', ['booking', 'date'], booking.date, this.uses('booking.date')),
          whole('Price of one reservation', ['booking', 'price'], booking.price, ['Charge check']),
          whole('Logins are valid until', ['credentialsExpireAt'], credentialsExpireAt, [
            'Must be later than the end of the test',
          ]),
        ],
        data: null,
        addable: [],
      },
    ];
  });

  protected readonly logins = computed(() =>
    Object.entries(this.store.mapping().users.headers).map(([name, { path, prefix }]) => ({
      name,
      prefix,
      pointer: path,
      path: [...RESPONSE, 'users', 'headers', name],
      // The value is a login, so it is not repeated on the screen.
      found: this.answer() === undefined ? null : mappedValue(this.user(), path) !== undefined,
    })),
  );
  protected readonly userFields = computed(() => fieldsIn(this.user()));

  protected issueAt(path: JsonPath): string | null {
    return this.store.issueAt(path);
  }

  protected connect(path: JsonPath, pointer: string): void {
    this.store.set(path, pointer);
  }

  protected add(data: JsonPath, field: AnswerField | null): void {
    const path = [...RESPONSE, ...data];
    const taken = Object.keys(this.store.valueAt(path) ?? {});
    const last = field ? (pathOf(field.pointer).at(-1) ?? '') : '';
    const base = last.replace(/[^A-Za-z0-9_-]/g, '').replace(/^[^A-Za-z]+/, '') || 'value';
    const name = freeName(base, taken);
    this.store.set([...path, name], field?.pointer ?? '/' + name);
  }

  protected rename(path: JsonPath, field: HTMLInputElement): void {
    const old = path[path.length - 1];
    const name = field.value.trim();
    const exists = this.store.valueAt([...path.slice(0, -1), name]) !== undefined;
    if (name === '' || exists) {
      field.value = old;
    } else {
      this.store.rename(path, name);
    }
  }

  protected remove(path: JsonPath): void {
    this.store.remove(path);
  }

  protected changePrefix(path: JsonPath, text: string): void {
    // Without the space, "Bearer" and the token would be one word.
    const prefix = /^(Bearer|Basic|Token)$/i.test(text.trim()) ? text.trim() + ' ' : text;
    if (prefix === '') {
      this.store.remove([...path, 'prefix']);
    } else {
      this.store.set([...path, 'prefix'], prefix);
    }
  }

  protected addLogin(): void {
    const used = this.logins().map((login) => login.name);
    const name = used.includes('Authorization')
      ? freeName('X-Session-Token', used)
      : 'Authorization';
    this.store.set([...RESPONSE, 'users', 'headers', name], { path: '/token' });
  }

  private row(
    label: string,
    path: string[],
    pointer: string,
    sample: JsonValue | undefined,
    fields: AnswerField[],
    usedFor: string[],
  ): Row {
    const value = mappedValue(sample, pointer);
    return {
      label,
      path: [...RESPONSE, ...path],
      pointer,
      fields,
      found: shortText(value),
      missing: sample !== undefined && value === undefined,
      usedFor,
      key: null,
    };
  }

  private uses(variable: string): string[] {
    return this.store
      .usages()
      .filter((usage) => usage.variable === variable)
      .map(
        (usage) =>
          `${OPERATIONS.find(({ name }) => name === usage.operation)!.label} (${usage.place})`,
      );
  }

  protected readonly fieldName = fieldName;
  protected readonly shortText = shortText;
}

function unused(fields: AnswerField[], used: string[]): AnswerField[] {
  return fields.filter((field) => !used.includes(field.pointer));
}
