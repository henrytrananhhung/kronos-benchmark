import { inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, filter, map, Observable, of, switchMap, tap } from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';
import { ApplicationsService } from '~/core/services/applications.service';
import { ConfirmationService } from '~/shared/components/confirmation-dialog/confirmation.service';
import { ApplicationSummary, sharedWithMe } from '~/shared/models/application.model';
import { freeName, getAt, hasInexactNumber, JsonValue, setAt } from '../utils/json-document';
import { idFrom, StepId } from '../utils/setup';
import { ConfigurationStore, forgetInTab } from './configuration.store';

const ID = ['application', 'id'];
const NAME = ['application', 'name'];
const ONLY_THE_OWNER: ApiError = {
  code: 'FORBIDDEN',
  message: 'Only the owner of this application can see, export or copy its setup.',
  issues: [],
};

/** Opens, saves and leaves applications, and moves between the steps. Nothing here calls a participant application. */
@Injectable({ providedIn: 'root' })
export class SetupFlow {
  private readonly store = inject(ConfigurationStore);
  private readonly applications = inject(ApplicationsService);
  private readonly confirmation = inject(ConfirmationService);
  private readonly router = inject(Router);

  readonly saved = signal<ApplicationSummary[] | null>(null);
  readonly error = signal<ApiError | null>(null);
  readonly busy = signal(false);

  /**
   * Loads the list of saved applications. The open application takes its fresh summary too, so that an approval or a
   * revocation of its target shows in every step at once.
   */
  refresh(): void {
    this.applications.findAll().subscribe({
      next: (saved) => {
        this.saved.set(saved);
        const open = saved.find(({ id }) => id === this.store.summary()?.id);
        if (open) {
          this.store.updateSummary(open);
        }
      },
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
  }

  /** @param details part of a step, such as one API */
  go(step: StepId, details: Record<string, string | undefined> = {}): void {
    this.error.set(null);
    void this.router.navigate(['/my-app/setup', step], {
      queryParams: { app: this.store.summary()?.id, ...details },
    });
  }

  saveAndGo(step: StepId, details: Record<string, string | undefined> = {}): void {
    this.save().subscribe((done) => done && this.go(step, details));
  }

  /** Saves finished and unfinished work, and the typed key. False when something prevented it. */
  save(): Observable<boolean> {
    this.error.set(null);
    if (!this.store.dirty()) {
      return of(true);
    }
    if (this.store.textAt(ID) === '') {
      this.error.set({
        code: 'NO_NAME',
        message: 'Enter a name for your application first. Your work is saved under this name.',
        issues: [],
      });
      return of(false);
    }
    const replaced = this.replaced();
    return (replaced ? this.mayReplace(replaced) : of(true)).pipe(
      switchMap((confirmed) => (confirmed ? this.saveNow(replaced?.revision ?? null) : of(false))),
    );
  }

  /** Opens what is saved now, after somebody else has changed it. Asks before the changes on the screen are lost. */
  reload(): void {
    const id = this.store.summary()?.id;
    if (id) {
      this.unlessUnsaved(() =>
        this.store.open(id).subscribe({
          error: (error: unknown) => this.error.set(toApiError(error)),
        }),
      );
    }
  }

  /** An ID that no other saved application has. */
  freeId(name: string): string {
    const id = idFrom(name);
    return id === ''
      ? ''
      : freeName(
          id,
          (this.saved() ?? []).map((other) => other.id),
        );
  }

  startNew(): void {
    this.unlessUnsaved(() => {
      this.store.startNew();
      this.go('connection');
    });
  }

  /** Opens a text that is not saved yet, for example an imported file. */
  startWith(text: string): void {
    this.unlessUnsaved(() => {
      this.store.start(text);
      this.go('connection');
    });
  }

  /** Somebody whom the owner only lets run the application gets Run Benchmark, where trials and benchmarks start. */
  open(application: ApplicationSummary, step: StepId): void {
    if (sharedWithMe(application)) {
      void this.router.navigate(['/run'], { queryParams: { application: application.id } });
      return;
    }
    if (this.store.summary()?.id === application.id) {
      // Already open: keep its unsaved text, but take what the list knows now, such as an approval of its target.
      this.store.updateSummary(application);
      this.go(step);
      return;
    }
    this.unlessUnsaved(() => {
      this.store.close();
      void this.router.navigate(['/my-app/setup', step], { queryParams: { app: application.id } });
    });
  }

  /** A copy with its own ID and name. It is saved only when somebody saves it. */
  duplicate(application: ApplicationSummary): void {
    this.applications.find(application.id).subscribe({
      next: ({ configuration }) => {
        if (configuration === null) {
          this.error.set(ONLY_THE_OWNER);
          return;
        }
        if (hasInexactNumber(configuration)) {
          this.error.set({
            code: 'INEXACT_NUMBER',
            message:
              'This setup has a number that the browser would round. Export it, change the ID in the file, and import it again.',
            issues: [],
          });
          return;
        }
        const document = JSON.parse(configuration) as JsonValue;
        const name = `${String(getAt(document, NAME) ?? application.id)} (copy)`;
        const renamed = setAt(document, NAME, name);
        this.startWith(
          JSON.stringify(setAt(renamed, ID, this.freeId(`${application.id}-copy`)), null, 2) + '\n',
        );
      },
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
  }

  export(application: ApplicationSummary): void {
    this.applications.find(application.id).subscribe({
      next: ({ configuration }) =>
        configuration === null
          ? this.error.set(ONLY_THE_OWNER)
          : download(configuration, application.id),
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
  }

  /** Exactly the text on the screen. Keys and pasted answers are not part of it. */
  exportOpen(): void {
    download(this.store.text(), this.store.textAt(ID) || 'configuration');
  }

  delete(application: ApplicationSummary): void {
    this.error.set(null);
    this.confirmation
      .ask({
        title: `Delete “${application.name || application.id}”?`,
        text: 'The saved setup and its management key are removed. Reports of earlier benchmarks stay.',
        action: 'Delete the application',
        keep: 'Keep it',
      })
      .pipe(
        filter(Boolean),
        switchMap(() => this.applications.delete(application.id)),
      )
      .subscribe({
        next: () => {
          forgetInTab(application.id);
          if (this.store.summary()?.id === application.id) {
            this.store.close();
            // Its setup may be on the screen.
            void this.router.navigate(['/my-app']);
          }
          this.refresh();
        },
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }

  /** Only for administrators. Afterwards, no benchmark at this destination needs an approval again. */
  approveTarget(application: ApplicationSummary): void {
    const origin = application.target.origin ?? '';
    this.error.set(null);
    this.confirmation
      .ask({
        title: 'Approve this target?',
        text:
          'Kronos may then send benchmark traffic to this destination, for every application of this owner there. ' +
          'Approve it only when you know that the owner may test it. A new destination needs a new approval.',
        facts: [
          { label: 'Destination', value: origin, strong: true },
          { label: 'Application ID', value: application.id },
          { label: 'Owner', value: application.owner ?? 'Not known' },
        ],
        action: 'Approve the target',
        keep: 'Cancel',
      })
      .pipe(
        filter(Boolean),
        switchMap(() => this.applications.approveTarget(application.id, origin)),
      )
      .subscribe({
        next: () => this.refresh(),
        error: (error: unknown) => this.error.set(toApiError(error)),
      });
  }

  /** Only for administrators. A running benchmark goes on, and cleanups stay possible. */
  revokeTarget(application: ApplicationSummary): void {
    this.error.set(null);
    this.applications.revokeTarget(application.id).subscribe({
      next: () => this.refresh(),
      error: (error: unknown) => this.error.set(toApiError(error)),
    });
  }

  unlessUnsaved(action: () => void): void {
    this.error.set(null);
    if (!this.store.opened() || !this.store.dirty()) {
      action();
      return;
    }
    this.confirmation
      .ask({
        title: 'Discard your changes?',
        text: `“${this.store.textAt(NAME) || 'The new application'}” has changes that are not saved.`,
        action: 'Discard them',
        keep: 'Keep them',
      })
      .subscribe((confirmed) => confirmed && action());
  }

  /** Another saved application with the ID on the screen. */
  private replaced(): ApplicationSummary | null {
    const id = this.store.textAt(ID);
    return this.store.summary()?.id === id
      ? null
      : (this.saved()?.find((candidate) => candidate.id === id) ?? null);
  }

  private mayReplace(other: ApplicationSummary): Observable<boolean> {
    return this.confirmation.ask({
      title: 'Replace a saved application?',
      text: `“${other.name || other.id}” is already saved with the ID ${other.id}.`,
      action: 'Replace it',
      keep: 'Go back',
    });
  }

  private saveNow(replaced: string | null): Observable<boolean> {
    this.busy.set(true);
    return this.store.save(replaced).pipe(
      switchMap((saved) =>
        this.store.needsKey() && this.store.pendingKey() !== '' ? this.store.saveKey() : of(saved),
      ),
      tap(() => this.refresh()),
      map(() => true),
      catchError((error: unknown) => {
        this.error.set(toApiError(error));
        return of(false);
      }),
      tap(() => this.busy.set(false)),
    );
  }
}

function download(text: string, name: string): void {
  const url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `${name}.json`;
  link.click();
  URL.revokeObjectURL(url);
}
