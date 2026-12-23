import { signal } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiError, toApiError } from '~/core/services/api-error';

/** A call to the portal as a page shows it: whether it is under way, and why the last one failed. */
export class PortalCall {
  readonly busy = signal(false);
  readonly error = signal<ApiError | null>(null);

  /** The error of an earlier call goes away when the next one starts. */
  send<T>(call: Observable<T>, done: (answer: T) => void): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (answer) => {
        this.busy.set(false);
        done(answer);
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(toApiError(error));
      },
    });
  }
}
