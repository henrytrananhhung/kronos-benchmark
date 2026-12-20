import { computed, inject, Injectable, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, debounceTime, map, Observable, of, switchMap, tap } from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import { ApplicationSummary, SavedApplication } from '../../../shared/models/application.model';
import { forEachOperation, OperationName, operationOf } from '../../../shared/models/operations';
import { ConfigurationPreview, PreviewVariable } from '../models/preview.model';
import { exampleAnswer, standardAnswer } from '../utils/example-values';
import {
  freeName,
  getAt,
  hasInexactNumber,
  isObject,
  JsonPath,
  JsonValue,
  parseForDisplay,
  pathOf,
  removeAt,
  renameAt,
  setAt,
  toPointer,
} from '../utils/json-document';
import { fieldName, fieldsIn, firstItem } from '../utils/answer-fields';
import { SeedField } from '../utils/api-request';
import { readMapping, standardMapping, usagesIn } from '../utils/kronos-values';
import { NOTHING_PASTED, PastedRequest, safeToKeep } from '../utils/pasted-request';
import { openPoints } from '../utils/setup';
import { looksSecret } from '../utils/suggestions';
import { PreviewsService } from './previews.service';

/** Sample answers of the application. They help with choosing fields. */
export type SampleName = 'seed' | OperationName;
type Samples = Record<SampleName, string>;

const NO_SAMPLES: Samples = { seed: '', ...forEachOperation(() => '') };

/** Requests of the business APIs that somebody is working on. */
export type PastedRequests = Partial<Record<OperationName, PastedRequest>>;

/** Example response bodies of the business APIs, one for each case, such as "reserve:REJECTED:SPACE_TAKEN". */
export type CaseSamples = Record<string, string>;

/**
 * What stays in this browser tab: it can contain logins of test users, so it is never saved or exported. A safe copy
 * of the pasted seed request outlives the tab, see safeToKeep.
 */
interface TabData {
  samples: Samples;
  pastedSeedRequest: PastedRequest;
  pastedRequests: PastedRequests;
  caseSamples: CaseSamples;
}

/** What may outlive the tab: drafts of pasted requests without secrets. Response examples never. */
interface BrowserDraft extends PastedRequest {
  apis?: PastedRequests;
}

/**
 * Where every new application starts. Only real standards are set. Everything that a participant has to know or decide
 * is missing, so an untouched application never looks complete.
 */
const NEW_APPLICATION: JsonValue = {
  specVersion: '1',
  application: {},
  managementAuth: { type: 'BEARER' },
  money: { currency: 'USD', decimals: 2 },
  operations: {},
};

/**
 * The configuration on the screen. Its JSON text is the only state, so the visual editor and the JSON editor always
 * show the same, and fields without a place in the visual editor stay.
 */
@Injectable({ providedIn: 'root' })
export class ConfigurationStore {
  private readonly applications = inject(ApplicationsService);
  private readonly previews = inject(PreviewsService);

  readonly text = signal('');
  readonly samples = signal<Samples>(NO_SAMPLES);
  /** A seed request that somebody is working on. It becomes part of the configuration when all is decided. */
  readonly pastedSeedRequest = signal<PastedRequest>(NOTHING_PASTED);
  /** Business requests that somebody is working on. Each becomes part of the configuration when all is decided. */
  readonly pastedRequests = signal<PastedRequests>({});
  readonly caseSamples = signal<CaseSamples>({});
  /** Typed, but not stored yet. It only lives in memory, and no answer of the backend ever contains it. */
  readonly pendingKey = signal('');
  /** What the backend knows about the saved configuration. Null for a new one. */
  readonly summary = signal<ApplicationSummary | null>(null);
  readonly previewError = signal<ApiError | null>(null);
  /** Changes when another application is opened or started, but not when it is saved. */
  readonly session = signal(0);

  private readonly savedText = signal('');
  /** The revision of the saved text. Not the one of the summary, which is read again without the text. */
  private revision: string | null = null;
  private readonly answer = signal<{ text: string; preview: ConfigurationPreview } | null>(null);
  private readonly knownVariables = signal<Partial<Record<SampleName, PreviewVariable[]>>>({});

  readonly opened = computed(() => this.text() !== '');
  /** Whether Seed, Audit and Cleanup need a management key. Only the explicit choice of None says no. */
  readonly needsKey = computed(() => this.textAt(['managementAuth', 'type']) !== 'NONE');
  readonly dirty = computed(
    () => this.text() !== this.savedText() || (this.needsKey() && this.pendingKey() !== ''),
  );
  /** The last findings and requests. They may be a moment older than the text, see upToDate. */
  readonly preview = computed(() => this.answer()?.preview ?? null);
  readonly upToDate = computed(() => this.answer()?.text === this.text());
  readonly issues = computed(() => this.preview()?.issues ?? this.summary()?.issues ?? []);
  readonly openPoints = computed(() => openPoints(this.issues()));
  /** Whether a key is stored for the address on the screen. */
  readonly keySaved = computed(
    () =>
      this.summary()?.keySaved === true &&
      this.summary()?.baseUrl === this.textAt(['application', 'baseUrl']),
  );
  /** Whether nothing about the management key is left to do. */
  readonly keyReady = computed(() => this.keySaved() || !this.needsKey());

  readonly document = computed<JsonValue | undefined>(() => {
    try {
      return JSON.parse(this.text()) as JsonValue;
    } catch {
      return undefined;
    }
  });
  /** Why the visual editor cannot be used. It must never change something that it cannot show. */
  readonly visualProblem = computed(() => {
    if (!isObject(this.document())) {
      return 'This is not a JSON object yet. Correct it in the JSON editor.';
    }
    if (hasInexactNumber(this.text())) {
      return 'The configuration has a number with so many digits that the visual editor would round it. Use the JSON editor, or write the number as text.';
    }
    const repeated = this.issues().find((issue) => /duplicate/i.test(issue.message));
    return repeated && this.upToDate()
      ? 'A field exists twice. Remove one in the JSON editor.'
      : null;
  });

  readonly customAnswer = computed(() => this.valueAt(['seed', 'response']) !== undefined);
  /** Whether the business APIs need the login of each user. Missing means yes, as before Phase 4.2. */
  readonly needsLogin = computed(() => this.textAt(['applicationAuth', 'type']) !== 'NONE');
  readonly usages = computed(() => usagesIn(this.document()));
  /** Whether values on the screen are invented, because nobody has pasted an answer in this tab. */
  readonly illustrative = computed(() => this.samples().seed.trim() === '');
  /** The pasted answer of the Seed API, or an invented one with the same fields. */
  readonly seedText = computed(() =>
    this.illustrative() ? JSON.stringify(this.inventedAnswer()) : this.samples().seed,
  );
  readonly seedAnswer = computed(() => parseForDisplay(this.seedText()));
  readonly mapping = computed(() => {
    const response = this.valueAt(['seed', 'response']);
    return response === undefined ? standardMapping(this.seedAnswer()) : readMapping(response);
  });

  constructor() {
    toObservable(computed(() => ({ text: this.text(), seed: this.seedText() })))
      .pipe(
        debounceTime(300),
        switchMap(({ text, seed }) => (text === '' ? of(null) : this.load(text, seed))),
        takeUntilDestroyed(),
      )
      .subscribe();
  }

  valueAt(path: JsonPath): JsonValue | undefined {
    return getAt(this.document(), path);
  }

  textAt(path: JsonPath): string {
    const value = this.valueAt(path);
    return typeof value === 'string' ? value : '';
  }

  set(path: JsonPath, value: JsonValue): void {
    this.write(setAt(this.document(), path, value));
  }

  /** Writes what somebody has typed. An empty field is a missing value, so that unfinished work can be saved. */
  setText(path: JsonPath, text: string): void {
    if (text === '') {
      this.remove(path);
    } else {
      this.set(path, text);
    }
  }

  /**
   * Records whether the business APIs need a login. Without one, the login headers of the seed response are removed,
   * because Kronos would send none. How Seed, Audit and Cleanup are protected is a separate choice.
   */
  chooseLogin(needed: boolean): void {
    let document: JsonValue = this.document() ?? {};
    if (needed) {
      document = removeAt(document, ['applicationAuth'], false);
    } else {
      document = setAt(document, ['applicationAuth'], { type: 'NONE' });
      document = removeAt(document, ['seed', 'response', 'users', 'headers'], false);
      document = removeAt(document, ['seed', 'response', 'credentialsExpireAt'], false);
    }
    this.write(document);
  }

  /**
   * Records how Seed, Audit and Cleanup are protected. A header has no default, because only the team knows its name.
   * With NONE, a typed key is forgotten. A key that is already stored stays stored, and is not sent.
   */
  chooseManagementAuth(type: string): void {
    if (type === 'NONE') {
      this.pendingKey.set('');
    }
    this.set(['managementAuth'], { type });
  }

  /** Removes a value. With prune, groups that become empty disappear too. */
  remove(path: JsonPath, prune = false): void {
    this.write(removeAt(this.document() ?? {}, path, prune));
  }

  rename(path: JsonPath, name: string): void {
    this.write(renameAt(this.document() ?? {}, path, name));
  }

  /** The finding for exactly one place. */
  issueAt(path: JsonPath): string | null {
    const location = toPointer(path);
    const issue = this.issues().find((candidate) => candidate.location === location);
    return issue ? [issue.message, issue.hint].filter(Boolean).join('. ') : null;
  }

  /** What a request may use. Stays known while the configuration is being corrected. */
  variables(name: SampleName): PreviewVariable[] {
    return this.knownVariables()[name] ?? [];
  }

  setSample(name: SampleName, text: string): void {
    this.samples.update((samples) => ({ ...samples, [name]: text }));
    this.keepInTab();
  }

  setPastedSeedRequest(pasted: PastedRequest): void {
    this.pastedSeedRequest.set(pasted);
    this.keepInTab();
  }

  pastedRequest(operation: OperationName): PastedRequest {
    return this.pastedRequests()[operation] ?? { line: '', text: '', decisions: {} };
  }

  setPastedRequest(operation: OperationName, pasted: PastedRequest): void {
    this.pastedRequests.update((all) => ({ ...all, [operation]: pasted }));
    this.keepInTab();
  }

  setCaseSample(name: string, text: string): void {
    this.caseSamples.update((samples) => ({ ...samples, [name]: text }));
    this.keepInTab();
  }

  /**
   * Fields of the pasted Seed response that no request uses yet, for a business API. Only with a real response, never
   * with invented values, and never fields that look like secrets. Space fields only for a reservation.
   */
  seedFields(operation: OperationName): SeedField[] {
    if (!this.customAnswer() || this.illustrative()) {
      return [];
    }
    const { users, spaces } = this.mapping();
    const lists = [
      {
        list: 'users' as const,
        items: users.items,
        used: [
          ...Object.values(users.data),
          users.userId,
          ...Object.values(users.headers).map(({ path }) => path),
        ],
      },
      ...(operationOf(operation).usesSpace
        ? [
            {
              list: 'spaces' as const,
              items: spaces.items,
              used: [...Object.values(spaces.data), spaces.spaceId, spaces.number],
            },
          ]
        : []),
    ];
    return lists.flatMap(({ list, items, used }) =>
      fieldsIn(firstItem(this.seedAnswer(), items))
        .filter(({ pointer }) => pointer !== '' && !used.includes(pointer) && !looksSecret(pointer))
        .map(({ pointer, value }) => ({
          list,
          pointer,
          label: `${fieldName(items)}[].${fieldName(pointer)}`,
          value,
        })),
    );
  }

  /**
   * Makes a field of the seed answer available to the business requests and returns its variable. The name comes from
   * the field, so nobody has to invent one.
   */
  connectSeedField(list: 'users' | 'spaces', pointer: string): string {
    const path = ['seed', 'response', list, 'data'];
    const variables = list === 'users' ? 'user.data.' : 'space.data.';
    const data = this.valueAt(path);
    const names = isObject(data) ? Object.entries(data) : [];
    const existing = names.find(([, connected]) => connected === pointer);
    if (existing) {
      return variables + existing[0];
    }
    const last = pathOf(pointer).at(-1) ?? '';
    const base = last.replace(/[^A-Za-z0-9_-]/g, '').replace(/^[^A-Za-z]+/, '') || 'value';
    const name = freeName(
      base,
      names.map(([taken]) => taken),
    );
    this.set([...path, name], pointer);
    return variables + name;
  }

  /** An application whose setup is withheld, because the owner only lets this person run it, is not opened. */
  open(id: string): Observable<SavedApplication> {
    return this.applications.find(id).pipe(
      tap((saved) => {
        if (saved.configuration === null) {
          return;
        }
        this.show(saved.configuration, keptInTab(id) ?? keptInBrowser(id));
        this.savedText.set(saved.configuration);
        this.revision = saved.summary.revision;
        this.summary.set(saved.summary);
      }),
    );
  }

  /** Reads the summary again, for example after a run. The configuration on the screen stays as it is. */
  refreshSummary(): Observable<SavedApplication> {
    return this.applications
      .find(this.summary()?.id ?? '')
      .pipe(tap((saved) => this.summary.set(saved.summary)));
  }

  /**
   * Takes a summary that was read elsewhere, for example with the list on My App after a target approval. Only for the
   * open application. The text on the screen and the revision it is based on stay as they are.
   */
  updateSummary(fresh: ApplicationSummary): void {
    if (this.summary()?.id === fresh.id) {
      this.summary.set(fresh);
    }
  }

  /** Starts an application that is described from the beginning. */
  startNew(): void {
    this.start(JSON.stringify(NEW_APPLICATION, null, 2) + '\n');
  }

  /** Starts with a text that is not saved yet. */
  start(text: string): void {
    this.show(text, null);
    this.savedText.set('');
    this.revision = null;
    this.summary.set(null);
  }

  /** Forgets the open application, for example after it was deleted. */
  close(): void {
    this.start('');
  }

  /** @param replaced the revision of another saved application that the user agreed to replace, or null */
  save(replaced: string | null = null): Observable<SavedApplication> {
    const text = this.text();
    const id = this.textAt(['application', 'id']);
    const basedOn = this.summary()?.id === id ? this.revision : replaced;
    return this.applications.save(id, text, basedOn).pipe(
      tap((saved) => {
        this.savedText.set(text);
        this.revision = saved.summary.revision;
        this.summary.set(saved.summary);
        this.keepInTab();
      }),
    );
  }

  /** Stores the typed key for the saved application. Earlier runs may count as outdated afterwards. */
  saveKey(): Observable<SavedApplication> {
    const id = this.summary()?.id ?? '';
    return this.applications.saveKey(id, this.pendingKey()).pipe(
      tap(() => this.pendingKey.set('')),
      switchMap(() => this.applications.find(id)),
      tap((saved) => this.summary.set(saved.summary)),
    );
  }

  /** What Kronos would make of a change that is not decided yet. The configuration stays as it is. */
  previewWith(path: JsonPath, value: JsonValue): Observable<ConfigurationPreview> {
    return this.previews.create(
      JSON.stringify(setAt(this.document(), path, value)),
      this.seedText(),
    );
  }

  private write(document: JsonValue): void {
    this.text.set(JSON.stringify(document, null, 2) + '\n');
  }

  private show(text: string, kept: TabData | null): void {
    this.session.update((session) => session + 1);
    this.answer.set(null);
    this.knownVariables.set({});
    this.pendingKey.set('');
    this.text.set(text);
    this.samples.set(kept?.samples ?? NO_SAMPLES);
    this.pastedSeedRequest.set(kept?.pastedSeedRequest ?? NOTHING_PASTED);
    this.pastedRequests.set(kept?.pastedRequests ?? {});
    this.caseSamples.set(kept?.caseSamples ?? {});
  }

  private inventedAnswer(): JsonValue {
    const response = this.valueAt(['seed', 'response']);
    const inMinorUnits = this.valueAt(['money', 'unit']) === 'MINOR';
    if (response !== undefined) {
      return exampleAnswer(readMapping(response), inMinorUnits);
    }
    const names = (prefix: string) =>
      this.usages()
        .filter(({ variable }) => variable.startsWith(prefix))
        .map(({ variable }) => variable.slice(prefix.length));
    return standardAnswer(names('user.data.'), names('space.data.'), inMinorUnits);
  }

  private load(text: string, seed: string): Observable<unknown> {
    return this.previews.create(text, seed).pipe(
      tap((preview) => {
        this.previewError.set(null);
        this.answer.set({ text, preview });
        const requests = Object.entries({ ...preview.management, ...preview.operations });
        this.knownVariables.update((known) => ({
          ...known,
          ...Object.fromEntries(requests.map(([name, request]) => [name, request.variables])),
        }));
      }),
      map(() => null),
      catchError((error: unknown) => {
        this.previewError.set(toApiError(error));
        return of(null);
      }),
    );
  }

  private keepInTab(): void {
    const id = this.summary()?.id;
    if (id) {
      const data: TabData = {
        samples: this.samples(),
        pastedSeedRequest: this.pastedSeedRequest(),
        pastedRequests: this.pastedRequests(),
        caseSamples: this.caseSamples(),
      };
      sessionStorage.setItem(storageKey(id), JSON.stringify(data));
      keepInBrowser(id, this.pastedSeedRequest(), this.pastedRequests());
    }
  }
}

/**
 * Keeps unfinished work on the seed request in this browser, without values that look like secrets or logins. While
 * the text is no JSON, it cannot be checked, so the last safe copy stays.
 */
function keepInBrowser(id: string, pasted: PastedRequest, apis: PastedRequests): void {
  const before = readDraft(id);
  const started = (request: PastedRequest) =>
    request.text.trim() !== '' || (request.line ?? '').trim() !== '';
  // While a text is no JSON, it cannot be checked, so the last safe copy of it stays.
  const seed = pasted.text.trim() === '' ? NOTHING_PASTED : (safeToKeep(pasted) ?? before);
  const safeApis = Object.fromEntries(
    Object.entries(apis)
      .filter(([, request]) => started(request))
      .map(([name, request]) => [
        name,
        safeToKeep(request) ?? before?.apis?.[name as OperationName] ?? null,
      ])
      .filter(([, request]) => request !== null),
  ) as PastedRequests;
  const draft: BrowserDraft = { ...(seed ?? NOTHING_PASTED), apis: safeApis };
  if (!started(draft) && Object.keys(safeApis).length === 0) {
    localStorage.removeItem(draftKey(id));
  } else {
    localStorage.setItem(draftKey(id), JSON.stringify(draft));
  }
}

function readDraft(id: string): BrowserDraft | null {
  const text = localStorage.getItem(draftKey(id));
  if (text === null) {
    return null;
  }
  try {
    const draft = JSON.parse(text) as Partial<BrowserDraft>;
    return typeof draft.text === 'string' && typeof draft.decisions === 'object'
      ? { text: draft.text, decisions: draft.decisions ?? {}, apis: draft.apis ?? {} }
      : null;
  } catch {
    return null;
  }
}

function keptInBrowser(id: string): TabData | null {
  const draft = readDraft(id);
  return (
    draft && {
      samples: NO_SAMPLES,
      pastedSeedRequest: { text: draft.text, decisions: draft.decisions },
      pastedRequests: draft.apis ?? {},
      caseSamples: {},
    }
  );
}

function keptInTab(id: string): TabData | null {
  const text = sessionStorage.getItem(storageKey(id));
  const data = text ? (JSON.parse(text) as Partial<TabData>) : null;
  return (
    data && {
      samples: { ...NO_SAMPLES, ...data.samples },
      pastedSeedRequest: data.pastedSeedRequest ?? NOTHING_PASTED,
      pastedRequests: data.pastedRequests ?? {},
      caseSamples: data.caseSamples ?? {},
    }
  );
}

/** Removes what this tab knows about an application that no longer exists. */
export function forgetInTab(id: string): void {
  sessionStorage.removeItem(storageKey(id));
  localStorage.removeItem(draftKey(id));
}

function draftKey(id: string): string {
  return `kronos.draft.${id}`;
}

function storageKey(id: string): string {
  return `kronos.tab.${id}`;
}
