import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelect, MatSelectModule } from '@angular/material/select';
import { catchError, debounceTime, filter, map, of, switchMap } from 'rxjs';
import { toApiError } from '../../../../core/services/api-error';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { JsonEditorComponent } from '../../../../shared/components/json-editor/json-editor.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { OperationName } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { fieldName, shortText } from '../../utils/answer-fields';
import {
  ApiSuggestion,
  buildOperation,
  placeOfIssue,
  readApiRequest,
  RequestValue,
  SeedField,
  suggestForApiRequest,
} from '../../utils/api-request';
import { isObject, JsonObject, JsonPath, JsonValue, toPointer } from '../../utils/json-document';
import {
  groupValues,
  OPERATIONS,
  placeholder,
  valueLabel,
  variableOf,
  variablesIn,
} from '../../utils/kronos-values';
import {
  applyDecisions,
  keepDecisions,
  nameOfPlace,
  NOT_KEPT,
  PastedRequest,
  readRequest,
  valuesIn,
} from '../../utils/pasted-request';
import { inWords } from '../../utils/setup';
import {
  hasLiteralText,
  hidesValue,
  looksSecret,
  maskedJson,
  maskedUrl,
  suggestForSeedRequest,
} from '../../utils/suggestions';
import { DecisionListComponent } from '../decision-list/decision-list.component';
import { DecisionRowComponent } from '../decision-row/decision-row.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { TemplateTextComponent } from '../template-text/template-text.component';

const SEED_BODY = ['seed', 'request', 'body'];
const ALWAYS = 'always';
const TEXT = 'text';
const FIELD = 'field:';
const SEED_EXAMPLE = `For example:
{
  "batch": "demo-1",
  "page": { "from": 0, "size": 50 },
  "loginUntil": "2026-12-16T11:15:00Z"
}`;
const EXAMPLES: Record<OperationName, { line: string; body: string }> = {
  reserve: {
    line: 'PUT http://localhost:9000/v2/lots/12/claim',
    body: 'For example:\n{ "car": { "id": 2001 }, "day": "2026-12-17" }',
  },
  spaces: {
    line: 'GET http://localhost:9000/v2/lots?day=2026-12-17',
    body: 'A GET request has no body. Leave this empty.',
  },
  deposit: {
    line: 'POST http://localhost:9000/v2/balance/top-ups',
    body: 'For example:\n{ "requestId": "6f1c2c1e-0a53-4c7e-9d0b-6a1f5f0e7b11", "cents": 2000 }',
  },
};
const KINDS: Record<RequestValue['kind'], string> = {
  path: 'part of the path',
  query: 'URL parameter',
  body: '',
};

/** What Kronos may suggest for a value, whatever the request: the label, the reason, and what accepting does. */
interface Offer {
  label: string;
  reason: string;
  target: { variable: string } | { field: SeedField };
}

/**
 * A request that somebody has pasted, with one decision for each value. The configuration stays as it is until every
 * value is decided and the request is used. For the Seed API, the body is pasted. For a business API, also the method
 * and the address, whose numbers and URL parameters are values too.
 */
@Component({
  selector: 'kronos-paste-request',
  imports: [
    DecisionListComponent,
    DecisionRowComponent,
    JsonEditorComponent,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    RequestPreviewComponent,
    TemplateTextComponent,
  ],
  templateUrl: './paste-request.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class PasteRequestComponent {
  protected readonly store = inject(ConfigurationStore);
  private readonly confirmation = inject(ConfirmationService);

  /** The Seed API, or one of the business APIs. */
  readonly target = input<'seed' | OperationName>('seed');

  protected readonly operation = computed(() => {
    const target = this.target();
    return target === 'seed' ? null : target;
  });
  private readonly root = computed<JsonPath>(() => {
    const operation = this.operation();
    return operation ? ['operations', operation] : SEED_BODY;
  });
  protected readonly apiName = computed(() => {
    const operation = this.operation();
    return operation ? 'this API' : 'your Seed API';
  });
  /** Seed requests have fields, business requests also parts of the address and URL parameters. */
  protected readonly noun = computed(() => (this.operation() ? 'values' : 'fields'));
  protected readonly examples = computed(() => {
    const operation = this.operation();
    return operation ? EXAMPLES[operation] : { line: '', body: SEED_EXAMPLE };
  });

  /** Texts that somebody is writing. They count only after "Use this text". */
  private readonly drafts = signal<Record<string, string>>({});

  protected readonly pasted = computed<PastedRequest>(() => {
    const operation = this.operation();
    return operation ? this.store.pastedRequest(operation) : this.store.pastedSeedRequest();
  });
  private readonly baseUrl = computed(() => this.store.textAt(['application', 'baseUrl']));
  /** The pasted request, read. For the Seed API there is only a body. */
  protected readonly read = computed(() => {
    const { line, text } = this.pasted();
    if (this.operation()) {
      return readApiRequest(line ?? '', text, this.baseUrl());
    }
    const { body, problem } = readRequest(text);
    const values: RequestValue[] = body
      ? valuesIn(body).map(({ pointer, value }) => ({
          place: pointer,
          name: pointer,
          kind: 'body',
          value,
        }))
      : [];
    return { method: null, path: '', otherAddress: null, query: [], body, values, problem };
  });
  private readonly values = computed(() => this.read().values);
  protected readonly started = computed(() => {
    const { line, text } = this.pasted();
    return text.trim() !== '' || (line ?? '').trim() !== '';
  });

  /** What the configuration would contain with all decisions so far. Undecided values are in it as they were pasted. */
  private readonly candidate = computed<JsonValue | null>(() => {
    const read = this.read();
    const decisions = this.pasted().decisions;
    if (read.problem !== null) {
      return null;
    }
    const operation = this.operation();
    if (!operation) {
      return read.body && applyDecisions(read.body, decisions);
    }
    if (read.method === null) {
      return null;
    }
    const before = this.store.valueAt(this.root());
    const {
      method: _m,
      path: _p,
      query: _q,
      body: _b,
      ...kept
    } = isObject(before) ? before : ({} as JsonObject);
    return { ...buildOperation(read, decisions), ...withDefaults(kept) };
  });

  /** Java builds the request, as in the benchmark. */
  private readonly checked = toSignal(
    toObservable(this.candidate).pipe(
      filter((candidate) => candidate !== null),
      debounceTime(300),
      switchMap((candidate) =>
        this.store.previewWith(this.root(), candidate).pipe(
          map((preview) => ({ candidate, preview, error: null as string | null })),
          catchError((error: unknown) =>
            of({ candidate, preview: null, error: toApiError(error).message }),
          ),
        ),
      ),
    ),
    { initialValue: null },
  );
  protected readonly preview = computed(() => {
    const preview = this.checked()?.preview;
    const operation = this.operation();
    return operation ? preview?.operations[operation] : preview?.management.seed;
  });
  protected readonly upToDate = computed(() => this.checked()?.candidate === this.candidate());
  protected readonly error = computed(() => this.checked()?.error ?? null);
  protected readonly variables = computed(() => {
    const operation = this.operation();
    return this.preview()?.variables ?? this.store.variables(operation ?? 'seed');
  });
  /** Values of Kronos in groups, such as the test run or each test user. */
  protected readonly optionGroups = computed(() =>
    groupValues(
      this.variables().map(({ name, sample }) => ({ name, label: valueLabel(name), sample })),
    ),
  );
  /** Fields of the Seed response that no request uses yet. Choosing one connects it in the Test data. */
  protected readonly seedFields = computed(() => {
    const operation = this.operation();
    return operation ? this.store.seedFields(operation) : [];
  });

  private readonly offers = computed(() => {
    const operation = this.operation();
    if (!operation) {
      const suggestions = suggestForSeedRequest(
        this.values().map(({ place, value }) => ({ pointer: place, value })),
      );
      return {
        suggestions: new Map<string, Offer>(
          [...suggestions].map(([place, { value, reason }]) => [
            place,
            { label: valueLabel(value), reason, target: { variable: value } },
          ]),
        ),
        alike: new Map<string, string[]>(),
      };
    }
    const { suggestions, alike } = suggestForApiRequest(
      this.values(),
      this.variables(),
      this.seedFields(),
      !this.store.illustrative(),
    );
    return {
      suggestions: new Map<string, Offer>(
        [...suggestions].map(([place, suggestion]: [string, ApiSuggestion]) => [
          place,
          { label: suggestion.label, reason: suggestion.reason, target: suggestion.value },
        ]),
      ),
      alike,
    };
  });

  /** Whether the editor is shown. After a paste, the text gets small and its secrets are hidden. */
  private readonly editing = signal(false);
  protected readonly showEditor = computed(
    () => this.editing() || !this.started() || this.read().problem !== null,
  );
  protected readonly masked = computed(() => maskedJson(this.pasted().text));
  protected readonly maskedLine = computed(() => maskedUrl(this.pasted().line ?? ''));
  protected readonly previewOpen = signal(false);
  /** Values that were replaced when the tab was closed, because they looked like secrets. */
  protected readonly notKept = computed(() =>
    this.values().some(({ value }) => value === NOT_KEPT),
  );
  private readonly compactView = viewChild<ElementRef<HTMLElement>>('compact');

  private readonly rootPointer = computed(() => toPointer(this.root()));
  /** Errors of the backend about the request: its path, URL parameters, body, or the request as a whole. */
  private readonly problems = computed(() => {
    const root = this.rootPointer();
    const own = this.operation()
      ? (location: string) =>
          ['path', 'query', 'body', 'method'].some((part) =>
            location.startsWith(`${root}/${part}`),
          ) || location === root
      : (location: string) => location.startsWith(root);
    return (this.checked()?.preview?.issues ?? []).filter(
      (issue) =>
        issue.severity === 'ERROR' &&
        issue.missing === null &&
        own(issue.location) &&
        // A missing correlation or a waiting answer belongs to the responses, not to the request.
        !/PENDING|correlation/i.test(issue.message),
    );
  });
  private placeOf(location: string): string | null {
    const root = this.rootPointer();
    if (this.operation()) {
      return placeOfIssue(location, root, this.values());
    }
    const pointer = location.slice(root.length);
    return this.values().some(({ place }) => place === pointer) ? pointer : null;
  }
  /** Problems that belong to no single value. Before everything is decided, they are no news. */
  protected readonly generalProblems = computed(() =>
    this.open() > 0
      ? []
      : this.problems()
          .filter(({ location }) => this.placeOf(location) === null)
          .map(({ message, hint }) => inWords([message, hint].filter(Boolean).join('. '))),
  );

  protected readonly rows = computed(() =>
    this.values().map(({ place, name, kind, value }) => {
      const decision = this.pasted().decisions[place] as JsonValue | undefined;
      const offer = this.offers().suggestions.get(place);
      const alike = this.offers().alike.get(place);
      const secret = hidesValue(nameOfPlace(place));
      const draft = this.drafts()[place] ?? null;
      const issue = this.problems().find(({ location }) => this.placeOf(location) === place);
      return {
        place,
        value,
        name: kind === 'body' ? fieldName(name) : name,
        detail: KINDS[kind],
        pastedValue: value === NOT_KEPT ? 'not kept' : secret ? '•••' : shortText(value),
        keepable: value !== NOT_KEPT,
        ...this.describe(decision, value, secret),
        draft,
        draftReady: draft !== null && variablesIn(draft).length > 0,
        offer,
        question: alike
          ? `${alike.join(' and ')} have this value. Which one does your API expect?`
          : '',
        problem: issue ? inWords(issue.message) : null,
      };
    }),
  );
  readonly open = computed(() => this.rows().filter((row) => row.decided === null).length);
  /** Whether the request can become part of the configuration. Java has the last word. */
  readonly ready = computed(
    () =>
      this.candidate() !== null &&
      (this.operation() !== null || this.values().length > 0) &&
      this.open() === 0 &&
      this.upToDate() &&
      this.error() === null &&
      this.problems().length === 0,
  );

  readonly note = computed(() => {
    if (!this.started()) {
      return '';
    }
    const open = this.open();
    return open > 0 ? `${open} of ${this.rows().length} ${this.noun()} are not mapped yet` : '';
  });

  /** Writes the request into the configuration. Asks before it replaces another one. */
  use(done: () => void): void {
    const candidate = this.candidate();
    if (candidate === null || !this.ready()) {
      return;
    }
    const operation = this.operation();
    const write = () => {
      this.store.set(this.root(), candidate);
      this.setPasted(
        operation ? { line: '', text: '', decisions: {} } : { text: '', decisions: {} },
      );
      done();
    };
    const before = this.store.valueAt(this.root());
    const described = operation
      ? isObject(before) && before['path'] !== undefined
      : before !== undefined;
    if (!described) {
      write();
      return;
    }
    const label = OPERATIONS.find(({ name }) => name === operation)?.label;
    this.confirmation
      .ask(
        operation
          ? {
              title: `Replace the request of “${label}”?`,
              text: 'Method, address, URL parameters and body are replaced by the pasted ones. Your own headers, the responses and the reservation ID stay as they are.',
              action: 'Replace it',
              keep: 'Keep the old one',
            }
          : {
              title: 'Replace the request of your Seed API?',
              text: 'The request that you described before is replaced by the new one.',
              action: 'Replace it',
              keep: 'Keep the old one',
            },
      )
      .subscribe((confirmed) => confirmed && write());
  }

  protected edit(): void {
    this.editing.set(true);
  }

  protected doneEditing(): void {
    this.editing.set(false);
    setTimeout(() => this.compactView()?.nativeElement.focus());
  }

  protected pasteLine(line: string): void {
    // The body usually comes after the address, so the editor stays open until "Done editing".
    this.editing.set(true);
    const pasted = this.pasted();
    this.setPasted({ ...pasted, line, decisions: this.kept({ ...pasted, line }) });
  }

  protected paste(text: string): void {
    const before = this.pasted();
    const pasted = { ...before, text };
    if (this.operation()) {
      this.editing.set(true);
    }
    // A whole request at once is a paste. Somebody who types starts with an incomplete text.
    if (before.text.trim() === '' && readRequest(text).body !== null && !this.operation()) {
      this.doneEditing();
    }
    this.setPasted({ ...pasted, decisions: this.kept(pasted) });
  }

  /** While somebody types, the text is often wrong for a moment. Then nothing is forgotten. */
  private kept(pasted: PastedRequest): Record<string, JsonValue> {
    const operation = this.operation();
    if (!operation) {
      const { body } = readRequest(pasted.text);
      return body ? keepDecisions(body, pasted.decisions) : pasted.decisions;
    }
    const read = readApiRequest(pasted.line ?? '', pasted.text, this.baseUrl());
    if (read.problem !== null) {
      return pasted.decisions;
    }
    return Object.fromEntries(
      read.values
        .filter(({ place, value }) => {
          const decision = pasted.decisions[place] as JsonValue | undefined;
          return (
            decision !== undefined &&
            (decision === value ||
              (typeof decision === 'string' && variablesIn(decision).length > 0))
          );
        })
        .map(({ place }) => [place, pasted.decisions[place]]),
    );
  }

  protected choose(
    row: { place: string; value: JsonValue },
    choice: string,
    select: MatSelect,
  ): void {
    this.drafts.update(({ [row.place]: _, ...others }) => others);
    if (choice === ALWAYS) {
      this.keepAlways(row, select);
    } else if (choice === TEXT) {
      this.writeText(row.place, `${String(row.value)} `);
    } else if (choice.startsWith(FIELD)) {
      const field = this.seedFields().find(
        ({ list, pointer }) => `${FIELD}${list}:${pointer}` === choice,
      );
      if (field) {
        this.decide(row.place, placeholder(this.store.connectSeedField(field.list, field.pointer)));
      }
    } else {
      this.decide(row.place, placeholder(choice));
    }
  }

  /** Accepting a suggestion. A field of the Seed response is connected first. */
  protected accept(place: string, offer: Offer): void {
    const target = offer.target;
    const variable =
      'variable' in target
        ? target.variable
        : this.store.connectSeedField(target.field.list, target.field.pointer);
    this.decide(place, placeholder(variable));
  }

  protected writeText(place: string, text: string): void {
    this.drafts.update((drafts) => ({ ...drafts, [place]: text }));
  }

  /** A text is saved with the setup. Literal text in a field that looks like a secret needs a second look. */
  protected useText(place: string, text: string): void {
    const use = () => {
      this.drafts.update(({ [place]: _, ...others }) => others);
      this.decide(place, text);
    };
    if (!looksSecret(nameOfPlace(place)) || !hasLiteralText(text)) {
      use();
      return;
    }
    this.confirmation
      .ask({
        title: 'Save this text in your setup?',
        text: `“${this.nameOf(place)}” looks like a secret, and the text contains more than Kronos values. It is saved with your setup and is part of every export. The management key belongs in the step “Connection”.`,
        action: 'Save it in the setup',
        keep: 'Do not use it',
      })
      .subscribe((confirmed) => confirmed && use());
  }

  protected decide(place: string, decision: JsonValue): void {
    const pasted = this.pasted();
    this.setPasted({ ...pasted, decisions: { ...pasted.decisions, [place]: decision } });
  }

  private setPasted(pasted: PastedRequest): void {
    const operation = this.operation();
    if (operation) {
      this.store.setPastedRequest(operation, pasted);
    } else {
      this.store.setPastedSeedRequest(pasted);
    }
  }

  private nameOf(place: string): string {
    const value = this.values().find((candidate) => candidate.place === place);
    return value?.kind === 'body' ? fieldName(place) : (value?.name ?? place);
  }

  /** A fixed value is saved and exported, so a secret needs a second look. */
  private keepAlways(
    { place, value }: { place: string; value: JsonValue },
    select: MatSelect,
  ): void {
    if (value === NOT_KEPT) {
      select.value = null;
      return;
    }
    if (!looksSecret(nameOfPlace(place))) {
      this.decide(place, value);
      return;
    }
    this.confirmation
      .ask({
        title: 'Save this value in your setup?',
        text: `“${this.nameOf(place)}” looks like a secret. A value that is always the same is saved with your setup and is part of every export. The management key belongs in the step “Connection”.`,
        action: 'Save it in the setup',
        keep: 'Do not use it',
      })
      .subscribe((confirmed) => {
        if (confirmed) {
          this.decide(place, value);
        } else {
          // Nothing is decided, so the list must not show the refused choice.
          select.value = null;
        }
      });
  }

  private describe(decision: JsonValue | undefined, value: JsonValue, secret: boolean) {
    if (decision === undefined) {
      return { decided: null, decidedNote: '' };
    }
    const variable = variableOf(decision);
    if (variable !== null) {
      const sample = this.variables().find(({ name }) => name === variable)?.sample;
      return { decided: valueLabel(variable), decidedNote: sample ? `for example ${sample}` : '' };
    }
    return decision === value
      ? { decided: 'Always the same', decidedNote: secret ? '•••' : shortText(value) }
      : { decided: inWords(String(decision)), decidedNote: 'text with values' };
  }

  protected readonly ALWAYS = ALWAYS;
  protected readonly TEXT = TEXT;
  protected readonly FIELD = FIELD;
}

/**
 * Parts that a new business API starts with. Too much load is 429 or 503 for nearly every application, and the case
 * can be changed. Nothing about the business meaning of an answer is set.
 */
function withDefaults(kept: JsonObject): JsonObject {
  return kept['outcomes'] === undefined
    ? { ...kept, outcomes: [{ as: 'CAPACITY_ERROR', status: [429, 503] }] }
    : kept;
}
