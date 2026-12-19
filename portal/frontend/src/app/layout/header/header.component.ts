import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatToolbarModule } from '@angular/material/toolbar';
import { RouterLink } from '@angular/router';
import { catchError, map, Observable, of } from 'rxjs';
import { ApiError, toApiError } from '../../core/services/api-error';
import { SessionService } from '../../core/services/session.service';
import { Session } from '../../shared/models/session.model';

type SignIn = { session: Session; problem?: never } | { session?: never; problem: ApiError };

/**
 * The name of the product, the way to the Integration Guide from every page, and in the cloud the signed-in Google
 * account, or why it cannot use Kronos.
 */
@Component({
  selector: 'kronos-header',
  imports: [MatToolbarModule, RouterLink],
  templateUrl: './header.component.html',
  styleUrl: './header.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class HeaderComponent {
  /** Identity-Aware Proxy removes its sign-in cookie for this address and asks to sign in again. */
  protected readonly signOutUrl = '/?gcp-iap-mode=CLEAR_LOGIN_COOKIE';

  protected readonly signIn = toSignal(
    inject(SessionService)
      .me()
      .pipe(
        map((session): SignIn => ({ session })),
        catchError((error: unknown): Observable<SignIn> => of({ problem: toApiError(error) })),
      ),
  );
}
