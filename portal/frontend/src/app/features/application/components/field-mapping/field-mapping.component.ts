import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { ConfigurationStore } from '../../services/configuration.store';
import { PreviewVariable } from '../../models/preview.model';
import { fieldName, fieldsIn, firstItem } from '../../utils/answer-fields';
import { freeName, isContainer, isObject, JsonPath, JsonValue } from '../../utils/json-document';
import {
  Origin,
  originOf,
  placeholder,
  seedField,
  valueLabel,
  variableOf,
} from '../../utils/kronos-values';
import { looksSecret } from '../../utils/suggestions';
import { OriginChipComponent } from '../origin-chip/origin-chip.component';
import { TemplateTextComponent } from '../template-text/template-text.component';

type FixedKind = 'text' | 'number' | 'boolean' | 'null' | 'group' | 'list';

interface Row {
  key: string;
  path: JsonPath;
  value: JsonValue;
  /** "variable:" and a name, or the kind of a fixed value. */
  source: string;
  variable: string | null;
  origin: Origin;
  from: string;
  sample: string | null;
}

const KINDS: { kind: FixedKind; label: string; start: JsonValue }[] = [
  { kind: 'text', label: 'Text', start: '' },
  { kind: 'number', label: 'Number', start: 0 },
  { kind: 'boolean', label: 'Yes or no', start: true },
  { kind: 'null', label: 'Empty (null)', start: null },
  { kind: 'group', label: 'Group of fields', start: {} },
  { kind: 'list', label: 'List', start: [] },
];
const ALLOWED: Record<'json' | 'query' | 'header', FixedKind[]> = {
  json: ['text', 'number', 'boolean', 'null', 'group', 'list'],
  query: ['text', 'number', 'boolean'],
  header: ['text'],
};
const VARIABLE = 'variable:';
/** A field of the pasted seed answer that is not connected yet. */
const FIELD = 'field:';

/** Connects the fields of a request with Kronos values. Groups and lists show their own fields below. */
@Component({
  selector: 'kronos-field-mapping',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    OriginChipComponent,
    TemplateTextComponent,
  ],
  templateUrl: './field-mapping.component.html',
  styleUrl: './field-mapping.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class FieldMappingComponent {
  private readonly store = inject(ConfigurationStore);
  private readonly confirmation = inject(ConfirmationService);

  /** Place of the group or list in the configuration. It may not exist yet. */
  readonly path = input.required<JsonPath>();
  readonly variables = input.required<PreviewVariable[]>();
  readonly kinds = input<'json' | 'query' | 'header'>('json');
  readonly noun = input('field');
  /** Only the outermost group explains the columns. */
  readonly nested = input(false);

  protected readonly problem = signal<string | null>(null);

  protected readonly content = computed(() => this.store.valueAt(this.path()));
  protected readonly isList = computed(() => Array.isArray(this.content()));
  protected readonly rows = computed<Row[]>(() => {
    const content = this.content();
    return isContainer(content)
      ? Object.entries(content).map(([key, value]) => this.row(key, value as JsonValue))
      : [];
  });

  protected readonly seedValues = computed(() =>
    this.options().filter((option) => option.origin === 'seed'),
  );
  protected readonly kronosValues = computed(() =>
    this.options().filter((option) => option.origin === 'kronos'),
  );
  protected readonly fixedKinds = computed(() =>
    KINDS.filter(({ kind }) => ALLOWED[this.kinds()].includes(kind)),
  );

  /** Choosing one of them connects the field and uses it, so nobody has to go back to the test data first. */
  protected readonly otherFields = computed(() => {
    if (!this.store.customAnswer() || this.store.illustrative()) {
      return [];
    }
    const { users, spaces } = this.store.mapping();
    const lists = [
      {
        list: 'users',
        items: users.items,
        used: [
          ...Object.values(users.data),
          users.userId,
          ...Object.values(users.headers).map(({ path }) => path),
        ],
        offered: this.isOffered('user.userId'),
      },
      {
        list: 'spaces',
        items: spaces.items,
        used: [...Object.values(spaces.data), spaces.spaceId, spaces.number],
        offered: this.isOffered('space.spaceId'),
      },
    ];
    return lists
      .filter(({ offered }) => offered)
      .flatMap(({ list, items, used }) =>
        fieldsIn(firstItem(this.store.seedAnswer(), items))
          .filter(({ pointer }) => !used.includes(pointer) && !looksSecret(pointer))
          .map(({ pointer }) => ({
            source: `${FIELD}${list}:${pointer}`,
            label: `${fieldName(items)}[].${fieldName(pointer)}`,
          })),
      );
  });

  protected issueAt(path: JsonPath): string | null {
    return this.store.issueAt(path);
  }

  protected changeSource(row: Row, source: string): void {
    const value: JsonValue = source.startsWith(FIELD)
      ? placeholder(this.connect(source.slice(FIELD.length)))
      : source.startsWith(VARIABLE)
        ? placeholder(source.slice(VARIABLE.length))
        : KINDS.find(({ kind }) => kind === source)!.start;
    if (!isContainer(row.value) || Object.keys(row.value).length === 0) {
      this.store.set(row.path, value);
      return;
    }
    this.confirmation
      .ask({
        title: 'Remove the fields inside?',
        text: `"${row.key}" contains other fields. They are removed when you change its kind.`,
        action: 'Remove them',
        keep: 'Keep the fields',
      })
      .subscribe((confirmed) => {
        // Writing the same value again puts the old choice back on the screen.
        this.store.set(row.path, confirmed ? value : row.value);
      });
  }

  private connect(field: string): string {
    const [list, pointer] = field.split(/:(.*)/s);
    return this.store.connectSeedField(list as 'users' | 'spaces', pointer);
  }

  protected changeValue(row: Row, value: JsonValue): void {
    this.store.set(row.path, value);
  }

  protected changeNumber(row: Row, field: HTMLInputElement): void {
    const value = Number(field.value);
    if (field.value.trim() === '' || !Number.isFinite(value)) {
      field.value = String(row.value);
    } else {
      this.store.set(row.path, value);
    }
  }

  protected rename(row: Row, field: HTMLInputElement): void {
    const name = field.value.trim();
    const taken = name !== row.key && this.rows().some((other) => other.key === name);
    if (name === '' || taken) {
      this.problem.set(taken ? `"${name}" exists already` : 'A field needs a name');
      field.value = row.key;
      return;
    }
    this.problem.set(null);
    this.store.rename(row.path, name);
  }

  protected remove(row: Row): void {
    this.store.remove(row.path, this.kinds() !== 'json');
  }

  protected add(): void {
    const content = this.content();
    if (Array.isArray(content)) {
      this.store.set([...this.path(), String(content.length)], '');
      return;
    }
    const names = isObject(content) ? Object.keys(content) : [];
    const start = { json: 'newField', query: 'parameter', header: 'X-Header' }[this.kinds()];
    this.store.set([...this.path(), freeName(start, names)], '');
  }

  private readonly options = computed(() =>
    this.variables().map(({ name, sample }) => ({
      source: VARIABLE + name,
      label: valueLabel(name),
      origin: originOf(name),
      sample,
    })),
  );

  private row(key: string, value: JsonValue): Row {
    const variable = variableOf(value);
    return {
      key,
      path: [...this.path(), key],
      value,
      source: variable === null ? kindOf(value) : VARIABLE + variable,
      variable,
      origin: variable === null ? 'fixed' : originOf(variable),
      from: variable === null ? '' : this.from(variable),
      sample: this.variables().find(({ name }) => name === variable)?.sample ?? null,
    };
  }

  private from(variable: string): string {
    if (originOf(variable) === 'kronos') {
      return 'Kronos creates it';
    }
    return seedField(variable, this.store.mapping()) ?? 'Not mapped in the Seed response';
  }

  /** Keeps a value selectable that is not offered, so that it is shown and not lost. */
  protected isOffered(variable: string): boolean {
    return this.variables().some(({ name }) => name === variable);
  }

  protected readonly valueLabel = valueLabel;
}

function kindOf(value: JsonValue): FixedKind {
  if (value === null) {
    return 'null';
  }
  if (Array.isArray(value)) {
    return 'list';
  }
  switch (typeof value) {
    case 'number':
      return 'number';
    case 'boolean':
      return 'boolean';
    case 'object':
      return 'group';
    default:
      return 'text';
  }
}
