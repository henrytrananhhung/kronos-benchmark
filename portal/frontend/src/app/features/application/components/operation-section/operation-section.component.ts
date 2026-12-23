import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { OperationName, operationOf } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SetupFlow } from '~/features/application/services/setup-flow.service';
import { fieldName } from '~/features/application/utils/answer-fields';
import { METHODS } from '~/features/application/utils/api-request';
import { isObject } from '~/features/application/utils/json-document';
import { describeValue, valuesIn } from '~/features/application/utils/pasted-request';
import {
  acceptsForLater,
  caseIndex,
  CASES,
  missingCases,
} from '~/features/application/utils/response-cases';
import { ApiPart, apiStates, inWords, StepState } from '~/features/application/utils/setup';
import { count } from '~/shared/utils/numbers';
import { FieldMappingComponent } from '../field-mapping/field-mapping.component';
import { PasteRequestComponent } from '../paste-request/paste-request.component';
import { RequestIdComponent } from '../request-id/request-id.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { ResponseCasesComponent } from '../response-cases/response-cases.component';
import { PanelState, SetupPanelComponent } from '../setup-panel/setup-panel.component';
import { SpacesBoardComponent } from '../spaces-board/spaces-board.component';
import { TemplateTextComponent } from '../template-text/template-text.component';
import { SavedValue, SavedValuesComponent } from '../saved-values/saved-values.component';

/**
 * One business API in sections: the request, what the responses mean, and the ID of a reservation or how the spaces are
 * read. One section is open at a time.
 */
@Component({
  selector: 'kronos-operation-section',
  imports: [
    FieldMappingComponent,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatSelectModule,
    PasteRequestComponent,
    RequestIdComponent,
    RequestPreviewComponent,
    ResponseCasesComponent,
    SavedValuesComponent,
    SetupPanelComponent,
    SpacesBoardComponent,
    TemplateTextComponent,
  ],
  templateUrl: './operation-section.component.html',
  styleUrl: './operation-section.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class OperationSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  private readonly flow = inject(SetupFlow);

  readonly operation = input.required<OperationName>();
  /** Section from the address of the page. */
  readonly part = input<string>();

  protected readonly methods = METHODS;
  protected readonly explanation = computed(() => operationOf(this.operation()).explanation);
  protected readonly idHeading = computed(
    () => operationOf(this.operation()).record?.idHeading ?? '',
  );
  protected readonly hasBoard = computed(() => operationOf(this.operation()).hasBoard);
  protected readonly root = computed(() => ['operations', this.operation()]);
  protected readonly method = computed(() => this.store.textAt(this.at('method')));
  protected readonly variables = computed(() => this.store.variables(this.operation()));
  protected readonly described = computed(() => this.store.valueAt(this.at('path')) !== undefined);

  private readonly pasting = viewChild(PasteRequestComponent);
  private readonly pasteAgain = signal(false);
  protected readonly hasPasted = computed(() => {
    const { line, text } = this.store.pastedRequest(this.operation());
    return (line ?? '').trim() !== '' || text.trim() !== '';
  });
  protected readonly showPasting = computed(
    () => this.pasteAgain() || this.hasPasted() || !this.described(),
  );
  protected readonly pasteReady = computed(() => this.pasting()?.ready() ?? false);
  protected readonly pasteNote = computed(() => this.pasting()?.note() ?? '');
  protected readonly editingFields = signal(false);
  /** Own headers are shown when there are some. */
  protected readonly headersOpen = linkedSignal(() => this.headerCount() > 0);
  protected readonly previewOpen = signal(false);

  private readonly states = computed(() => apiStates(this.store.openPoints(), this.operation()));
  protected readonly requestState = computed<StepState>(() => {
    if (this.hasPasted() && this.showPasting()) {
      const open = this.pasting()?.open() ?? 0;
      return { kind: 'open', label: open > 0 ? `${open} to map` : 'Not used yet' };
    }
    return this.described() ? this.states().request : { kind: 'open', label: '1 to do' };
  });
  protected readonly responsesState = computed<StepState>(() => {
    const required = missingCases(this.operation(), this.rules()).length;
    const state = this.states().responses;
    return state.kind === 'done' && required > 0
      ? { kind: 'open', label: `${required} to do` }
      : state;
  });
  /** Only the ID connects an accepted request with its result, so the backend refuses a setup without it. */
  protected readonly idNeeded = computed(() => acceptsForLater(this.rules()));
  protected readonly idState = computed<StepState>(() =>
    this.idNeeded() && this.store.valueAt(this.at('correlation')) === undefined
      ? { kind: 'open', label: '1 to do' }
      : this.states().id,
  );
  protected readonly idPanel = computed<PanelState>(() =>
    this.idState().kind === 'done' && !this.idNeeded() ? 'optional' : this.idState().kind,
  );
  protected readonly boardState = computed(() => this.states().board);

  private readonly rules = computed(() => {
    const value = this.store.valueAt(this.at('outcomes'));
    return Array.isArray(value) ? value : [];
  });

  /** The address in words, such as "PUT /v2/lots/“Space ID”/claim". */
  protected readonly address = computed(() =>
    this.described() ? `${this.method()} ${inWords(this.store.textAt(this.at('path')))}` : '',
  );
  /** The saved values of the request in words, part by part. */
  protected readonly savedValues = computed<SavedValue[]>(() => {
    const variables = this.variables();
    const query = this.store.valueAt(this.at('query'));
    const body = this.store.valueAt(this.at('body'));
    return [
      ...Object.entries(isObject(query) ? query : {}).map(([name, value]) => ({
        key: `?${name}`,
        name,
        where: 'URL parameter',
        ...describeValue(`?${name}`, value, variables),
      })),
      ...(isObject(body)
        ? valuesIn(body).map(({ pointer, value }) => ({
            key: pointer,
            name: fieldName(pointer),
            ...describeValue(pointer, value, variables),
          }))
        : []),
    ];
  });
  protected readonly headerCount = computed(() => {
    const headers = this.store.valueAt(this.at('headers'));
    return isObject(headers) ? Object.keys(headers).length : 0;
  });

  protected readonly isPublic = computed(
    () => this.store.valueAt(this.at('publicAccess')) === true,
  );

  protected readonly requestSummary = computed(() => {
    if (this.hasPasted() && this.showPasting()) {
      return 'Pasted, not used yet';
    }
    if (!this.described()) {
      return 'Paste a request that works today';
    }
    return `${this.address()} · ${count(this.savedValues().length, 'value', 'values')}${
      this.headerCount() > 0 ? ` · ${this.headerCount()} own headers` : ''
    }`;
  });
  protected readonly responsesSummary = computed(() => {
    const rules = this.rules();
    const described = CASES[this.operation()]
      .filter(({ meaning }) => caseIndex(rules, meaning) >= 0)
      .map(({ label }) => label);
    return described.length > 0 ? described.join(' · ') : 'Say what your responses mean';
  });
  protected readonly idSummary = computed(() => {
    const from = this.store.textAt(this.at('correlation', 'from'));
    switch (from) {
      case 'response.body':
        return `In the response field ${fieldName(this.store.textAt(this.at('correlation', 'path')))}`;
      case 'response.header':
        return `In the response header ${this.store.textAt(this.at('correlation', 'name'))}`;
      case 'request':
        return 'Your application keeps the unique request ID of Kronos';
      default:
        return 'No ID: Kronos matches by user, space and amount';
    }
  });
  protected readonly boardSummary = computed(() => {
    const items = this.store.textAt(this.at('board', 'items'));
    if (items === '') {
      return 'Which field lists the spaces and marks a reserved one';
    }
    const reserved = this.store.valueAt(this.at('board', 'reservedWhen'));
    const condition = isObject(reserved) ? Object.keys(reserved).map(fieldName).join(', ') : '';
    return `${fieldName(items)}[] · ID ${fieldName(this.store.textAt(this.at('board', 'spaceId'))) || '?'}${
      condition ? ` · reserved by ${condition}` : ''
    }`;
  });

  /** One section is open at a time: the one in the address, or the first with something left to do. */
  protected readonly expanded = linkedSignal<
    { session: number; operation: OperationName; part: string | undefined },
    ApiPart | null
  >({
    source: () => ({
      session: this.store.session(),
      operation: this.operation(),
      part: this.part(),
    }),
    computation: ({ part, operation }) =>
      untracked(() => {
        if (part === 'request' || part === 'responses' || part === 'id') {
          return part;
        }
        if (part === 'board' && operationOf(operation).hasBoard) {
          return 'board';
        }
        if (this.requestState().kind !== 'done') {
          return 'request';
        }
        if (this.responsesState().kind !== 'done') {
          return 'responses';
        }
        return operationOf(operation).hasBoard && this.boardState().kind !== 'done'
          ? 'board'
          : null;
      }),
  });

  protected toggle(part: ApiPart): void {
    this.expanded.update((open) => (open === part ? null : part));
  }

  protected at(...names: string[]): string[] {
    return [...this.root(), ...names];
  }

  /** Missing means that a login is needed, so false is never written. */
  protected setPublic(isPublic: boolean): void {
    if (isPublic) {
      this.store.set(this.at('publicAccess'), true);
    } else {
      this.store.remove(this.at('publicAccess'));
    }
  }

  protected replaceRequest(): void {
    this.pasteAgain.set(true);
  }

  protected keepRequest(): void {
    this.pasteAgain.set(false);
    this.store.setPastedRequest(this.operation(), { line: '', text: '', decisions: {} });
  }

  /** Writes the pasted request into the setup, saves it and goes on with the responses. */
  protected useRequest(): void {
    this.pasting()?.use(() => {
      this.pasteAgain.set(false);
      this.flow.save().subscribe((saved) => saved && this.expanded.set('responses'));
    });
  }
}
