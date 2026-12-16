import { computed, inject, Injectable, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, debounceTime, map, Observable, of, switchMap, tap } from 'rxjs';
import { ApiError, toApiError } from '../../../core/services/api-error';
import { ApplicationsService } from '../../../core/services/applications.service';
import {
  ApplicationSummary,
  ExampleConfiguration,
  SavedApplication,
} from '../../../shared/models/application.model';
import { ConfigurationPreview, OperationName, PreviewVariable } from '../models/preview.model';
import {
  getAt,
  hasInexactNumber,
  isObject,
  JsonPath,
  JsonValue,
  parseForDisplay,
  removeAt,
  renameAt,
  setAt,
  toPointer,
} from '../utils/json-document';
import { readMapping, standardMapping, usagesIn } from '../utils/kronos-values';
import { PreviewsService } from './previews.service';

/** Sample answers of the application. They help with choosing fields. */
export type SampleName = 'seed' | OperationName;
type Samples = Record<SampleName, string>;

const NO_SAMPLES: Samples = { seed: '', reserve: '', deposit: '', spaces: '' };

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
  /** What the backend knows about the saved configuration. Null for a new one. */
  readonly summary = signal<ApplicationSummary | null>(null);
  readonly previewError = signal<ApiError | null>(null);

  private readonly savedText = signal('');
  private readonly answer = signal<{ text: string; preview: ConfigurationPreview } | null>(null);
  private readonly knownVariables = signal<Partial<Record<SampleName, PreviewVariable[]>>>({});

  readonly opened = computed(() => this.text() !== '');
  readonly dirty = computed(() => this.text() !== this.savedText());
  /** The last findings and requests. They may be a moment older than the text, see upToDate. */
  readonly preview = computed(() => this.answer()?.preview ?? null);
  readonly upToDate = computed(() => this.answer()?.text === this.text());
  readonly issues = computed(() => this.preview()?.issues ?? []);
  readonly errorCount = computed(
    () => this.issues().filter((issue) => issue.severity === 'ERROR').length,
  );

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

  readonly seedAnswer = computed(() => parseForDisplay(this.samples().seed));
  readonly customAnswer = computed(() => this.valueAt(['seed', 'response']) !== undefined);
  readonly mapping = computed(() => {
    const response = this.valueAt(['seed', 'response']);
    return response === undefined ? standardMapping(this.seedAnswer()) : readMapping(response);
  });
  readonly usages = computed(() => usagesIn(this.document()));

  constructor() {
    toObservable(computed(() => ({ text: this.text(), seed: this.samples().seed })))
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
    const id = this.summary()?.id;
    if (id) {
      this.keepSamples(id);
    }
  }

  open(id: string, examples: ExampleConfiguration[]): Observable<SavedApplication> {
    return this.applications.find(id).pipe(
      tap((saved) => {
        this.show(saved.configuration, keptSamples(id), examples);
        this.savedText.set(saved.configuration);
        this.summary.set(saved.summary);
      }),
    );
  }

  /** Starts with a text that is not saved yet. */
  start(text: string, examples: ExampleConfiguration[], seedResponse?: string): void {
    this.show(
      text,
      seedResponse === undefined ? null : { ...NO_SAMPLES, seed: seedResponse },
      examples,
    );
    this.savedText.set('');
    this.summary.set(null);
  }

  save(): Observable<SavedApplication> {
    const text = this.text();
    return this.applications.save(this.textAt(['application', 'id']), text).pipe(
      tap((saved) => {
        this.savedText.set(text);
        this.summary.set(saved.summary);
        this.keepSamples(saved.summary.id);
      }),
    );
  }

  saveKey(key: string): Observable<void> {
    const id = this.summary()?.id ?? '';
    return this.applications
      .saveKey(id, key)
      .pipe(tap(() => this.summary.update((summary) => summary && { ...summary, keySaved: true })));
  }

  private write(document: JsonValue): void {
    this.text.set(JSON.stringify(document, null, 2) + '\n');
  }

  private show(text: string, samples: Samples | null, examples: ExampleConfiguration[]): void {
    this.answer.set(null);
    this.knownVariables.set({});
    this.text.set(text);
    this.samples.set(samples ?? { ...NO_SAMPLES, seed: this.matchingSample(examples) });
  }

  /** The published sample answer that fits the format. Without one, people paste their own answer. */
  private matchingSample(examples: ExampleConfiguration[]): string {
    const response = JSON.stringify(this.valueAt(['seed', 'response']));
    const match = examples.find(
      (example) =>
        JSON.stringify(getAt(parseForDisplay(example.configuration), ['seed', 'response'])) ===
        response,
    );
    return match?.seedResponse ?? '';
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

  /** Samples stay in this browser tab. They may contain logins of test users, so they are never saved elsewhere. */
  private keepSamples(id: string): void {
    sessionStorage.setItem(storageKey(id), JSON.stringify(this.samples()));
  }
}

function keptSamples(id: string): Samples | null {
  const text = sessionStorage.getItem(storageKey(id));
  return text ? { ...NO_SAMPLES, ...(JSON.parse(text) as Samples) } : null;
}

function storageKey(id: string): string {
  return `kronos.samples.${id}`;
}
