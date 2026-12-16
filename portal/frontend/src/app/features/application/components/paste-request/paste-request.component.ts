import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelect, MatSelectModule } from '@angular/material/select';
import { catchError, debounceTime, filter, map, of, switchMap } from 'rxjs';
import { toApiError } from '../../../../core/services/api-error';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { JsonEditorComponent } from '../../../../shared/components/json-editor/json-editor.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ConfigurationStore } from '../../services/configuration.store';
import { fieldName, shortText } from '../../utils/answer-fields';
import { JsonValue, toPointer } from '../../utils/json-document';
import {
  groupValues,
  placeholder,
  valueLabel,
  variableOf,
  variablesIn,
} from '../../utils/kronos-values';
import {
  applyDecisions,
  keepDecisions,
  NOT_KEPT,
  readRequest,
  valuesIn,
} from '../../utils/pasted-request';
import { inWords } from '../../utils/setup';
import {
  hidesValue,
  looksSecret,
  maskedJson,
  suggestForSeedRequest,
} from '../../utils/suggestions';
import { DecisionListComponent } from '../decision-list/decision-list.component';
import { DecisionRowComponent } from '../decision-row/decision-row.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { TemplateTextComponent } from '../template-text/template-text.component';

const BODY = ['seed', 'request', 'body'];
const ALWAYS = 'always';
const TEXT = 'text';
const EXAMPLE = `For example:
{
  "batch": "demo-1",
  "page": { "from": 0, "size": 50 },
  "loginUntil": "2026-12-16T11:15:00Z"
}`;

/**
 * A request that somebody has pasted, with one decision for each value. The configuration stays as it is until every
 * value is decided and the request is used.
 */
@Component({
  selector: 'kronos-paste-request',
  imports: [
    DecisionListComponent,
    DecisionRowComponent,
    JsonEditorComponent,
    MatButtonModule,
    MessageComponent,
    MatFormFieldModule,
    MatSelectModule,
    RequestPreviewComponent,
    TemplateTextComponent,
  ],
  templateUrl: './paste-request.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class PasteRequestComponent {
  private readonly store = inject(ConfigurationStore);
  private readonly confirmation = inject(ConfirmationService);

  /** Texts that somebody is writing. They count only after "Use this text". */
  private readonly drafts = signal<Record<string, string>>({});

  protected readonly pasted = this.store.pastedSeedRequest;
  protected readonly read = computed(() => readRequest(this.pasted().text));
  private readonly values = computed(() => {
    const body = this.read().body;
    return body ? valuesIn(body) : [];
  });
  private readonly suggestions = computed(() => suggestForSeedRequest(this.values()));
  private readonly body = computed(() => {
    const body = this.read().body;
    return body && applyDecisions(body, this.pasted().decisions);
  });

  /** Java builds the request, as in the benchmark. Undecided values are in it as they were pasted. */
  private readonly candidate = toSignal(
    toObservable(this.body).pipe(
      filter((body) => body !== null),
      debounceTime(300),
      switchMap((body) =>
        this.store.previewWith(BODY, body).pipe(
          map((preview) => ({ body, preview, error: null as string | null })),
          catchError((error: unknown) =>
            of({ body, preview: null, error: toApiError(error).message }),
          ),
        ),
      ),
    ),
    { initialValue: null },
  );
  protected readonly preview = computed(() => this.candidate()?.preview?.management.seed);
  protected readonly upToDate = computed(() => this.candidate()?.body === this.body());
  protected readonly error = computed(() => this.candidate()?.error ?? null);
  protected readonly variables = computed(
    () => this.preview()?.variables ?? this.store.variables('seed'),
  );
  /** Values of Kronos in groups, such as the test run or each test user. */
  protected readonly optionGroups = computed(() =>
    groupValues(
      this.variables().map(({ name, sample }) => ({ name, label: valueLabel(name), sample })),
    ),
  );

  /** Whether the editor is shown. After a paste, the text gets small and its secrets are hidden. */
  private readonly editing = signal(false);
  protected readonly showEditor = computed(
    () => this.editing() || this.pasted().text.trim() === '' || this.read().problem !== null,
  );
  protected readonly masked = computed(() => maskedJson(this.pasted().text));
  protected readonly previewOpen = signal(false);
  /** Values that were replaced when the tab was closed, because they looked like secrets. */
  protected readonly notKept = computed(() =>
    this.values().some(({ value }) => value === NOT_KEPT),
  );
  private readonly compactView = viewChild<ElementRef<HTMLElement>>('compact');
  private readonly problems = computed(() =>
    (this.candidate()?.preview?.issues ?? []).filter(
      (issue) => issue.severity === 'ERROR' && issue.location.startsWith(toPointer(BODY)),
    ),
  );
  /** Problems that belong to no single value. Before everything is decided, they are no news. */
  protected readonly generalProblems = computed(() =>
    this.open() > 0
      ? []
      : this.problems()
          .filter(
            ({ location }) =>
              !this.values().some(({ pointer }) => location === toPointer(BODY) + pointer),
          )
          .map(({ message, hint }) => inWords([message, hint].filter(Boolean).join('. '))),
  );

  protected readonly rows = computed(() =>
    this.values().map(({ pointer, value }) => {
      const decision = this.pasted().decisions[pointer] as JsonValue | undefined;
      const suggestion = this.suggestions().get(pointer);
      const secret = hidesValue(pointer);
      const draft = this.drafts()[pointer] ?? null;
      const issue = this.problems().find(({ location }) => location === toPointer(BODY) + pointer);
      return {
        pointer,
        value,
        name: fieldName(pointer),
        pastedValue: value === NOT_KEPT ? 'not kept' : secret ? '•••' : shortText(value),
        keepable: value !== NOT_KEPT,
        ...this.describe(decision, value, secret),
        draft,
        draftReady: draft !== null && variablesIn(draft).length > 0,
        suggestion,
        suggestionLabel: suggestion ? valueLabel(suggestion.value) : null,
        problem: issue ? inWords(issue.message) : null,
      };
    }),
  );
  readonly open = computed(() => this.rows().filter((row) => row.decided === null).length);
  /** Whether the request can become part of the configuration. Java has the last word. */
  readonly ready = computed(
    () =>
      this.values().length > 0 &&
      this.open() === 0 &&
      this.upToDate() &&
      this.error() === null &&
      this.problems().length === 0,
  );

  readonly note = computed(() => {
    if (this.values().length === 0) {
      return '';
    }
    const open = this.open();
    return open > 0 ? `${open} of ${this.rows().length} fields are not mapped yet` : '';
  });

  /** Writes the request into the configuration. Asks before it replaces another one. */
  use(done: () => void): void {
    const body = this.body();
    if (!body || !this.ready()) {
      return;
    }
    const write = () => {
      this.store.set(BODY, body);
      this.store.setPastedSeedRequest({ text: '', decisions: {} });
      done();
    };
    if (this.store.valueAt(BODY) === undefined) {
      write();
      return;
    }
    this.confirmation
      .ask({
        title: 'Replace the request of your Seed API?',
        text: 'The request that you described before is replaced by the new one.',
        action: 'Replace it',
        keep: 'Keep the old one',
      })
      .subscribe((confirmed) => confirmed && write());
  }

  protected edit(): void {
    this.editing.set(true);
  }

  protected doneEditing(): void {
    this.editing.set(false);
    setTimeout(() => this.compactView()?.nativeElement.focus());
  }

  protected paste(text: string): void {
    const { body } = readRequest(text);
    const { decisions, text: before } = this.pasted();
    // A whole request at once is a paste. Somebody who types starts with an incomplete text.
    if (before.trim() === '' && body !== null) {
      this.doneEditing();
    }
    this.store.setPastedSeedRequest({
      text,
      // While somebody types, the JSON is often wrong for a moment. Then nothing is forgotten.
      decisions: body ? keepDecisions(body, decisions) : decisions,
    });
  }

  protected choose(
    row: { pointer: string; value: JsonValue },
    choice: string,
    select: MatSelect,
  ): void {
    this.drafts.update(({ [row.pointer]: _, ...others }) => others);
    if (choice === ALWAYS) {
      this.keepAlways(row, select);
    } else if (choice === TEXT) {
      this.writeText(row.pointer, `${String(row.value)} `);
    } else {
      this.decide(row.pointer, placeholder(choice));
    }
  }

  protected writeText(pointer: string, text: string): void {
    this.drafts.update((drafts) => ({ ...drafts, [pointer]: text }));
  }

  protected useText(pointer: string, text: string): void {
    this.drafts.update(({ [pointer]: _, ...others }) => others);
    this.decide(pointer, text);
  }

  protected decide(pointer: string, decision: JsonValue): void {
    const pasted = this.pasted();
    this.store.setPastedSeedRequest({
      ...pasted,
      decisions: { ...pasted.decisions, [pointer]: decision },
    });
  }

  /** A fixed value is saved and exported, so a secret needs a second look. */
  private keepAlways(
    { pointer, value }: { pointer: string; value: JsonValue },
    select: MatSelect,
  ): void {
    if (value === NOT_KEPT) {
      select.value = null;
      return;
    }
    if (!looksSecret(pointer)) {
      this.decide(pointer, value);
      return;
    }
    this.confirmation
      .ask({
        title: 'Save this value in your setup?',
        text: `“${fieldName(pointer)}” looks like a secret. A value that is always the same is saved with your setup and is part of every export. The management key belongs in the step “Connection”.`,
        action: 'Save it in the setup',
        keep: 'Do not use it',
      })
      .subscribe((confirmed) => {
        if (confirmed) {
          this.decide(pointer, value);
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

  protected readonly suggested = placeholder;
  protected readonly ALWAYS = ALWAYS;
  protected readonly TEXT = TEXT;
  protected readonly EXAMPLE = EXAMPLE;
}
