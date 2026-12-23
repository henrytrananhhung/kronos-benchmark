import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatTabsModule } from '@angular/material/tabs';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { SessionService } from '../../core/services/session.service';

const PAGES = [
  { path: '/my-app', label: 'My App' },
  { path: '/run', label: 'Run Benchmark' },
  { path: '/reports', label: 'Reports' },
];

/** The main pages. Admin appears only for administrators; the backend refuses everybody else anyway. */
@Component({
  selector: 'kronos-navigation',
  imports: [MatTabsModule, RouterLink, RouterLinkActive],
  templateUrl: './navigation.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NavigationComponent {
  private readonly admin = toSignal(
    inject(SessionService)
      .me()
      .pipe(
        map((session) => session.admin),
        catchError(() => of(false)),
      ),
    { initialValue: false },
  );

  protected readonly pages = computed(() =>
    this.admin() ? [...PAGES, { path: '/admin', label: 'Admin' }] : PAGES,
  );
}
