import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  NavigationEnd,
  NavigationError,
  NavigationSkipped,
  Router,
  RouterOutlet,
} from '@angular/router';
import { filter, map } from 'rxjs';
import { HeaderComponent } from './layout/header/header.component';
import { NavigationComponent } from './layout/navigation/navigation.component';
import { MessageComponent } from './shared/components/message/message.component';

@Component({
  selector: 'kronos-root',
  imports: [RouterOutlet, HeaderComponent, NavigationComponent, MessageComponent],
  templateUrl: './app.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AppComponent {
  /**
   * The address of a page that could not be opened, until another one opens. Usually its code is gone, because Kronos was
   * updated or rolled back meanwhile. Only the person loads the current version: a reload by itself could lose a setup
   * that is not saved, and repeat forever.
   */
  protected readonly failed = toSignal(
    inject(Router).events.pipe(
      filter(
        (event) =>
          event instanceof NavigationError ||
          event instanceof NavigationEnd ||
          event instanceof NavigationSkipped,
      ),
      map((event) => (event instanceof NavigationError ? event.url : null)),
    ),
    { initialValue: null },
  );
}
