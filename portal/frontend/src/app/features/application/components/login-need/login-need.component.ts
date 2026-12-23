import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatRadioModule } from '@angular/material/radio';
import { ConfigurationStore } from '~/features/application/services/configuration.store';

/**
 * Whether the business APIs need the login of each test user. This concerns only the business APIs: how
 * Seed, Audit and Cleanup are protected is a separate choice.
 */
@Component({
  selector: 'kronos-login-need',
  imports: [MatRadioModule],
  templateUrl: './login-need.component.html',
  styleUrl: '../../styles/choices.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-2' },
})
export class LoginNeedComponent {
  protected readonly store = inject(ConfigurationStore);

  protected choose(needed: boolean): void {
    if (needed !== this.store.needsLogin()) {
      this.store.chooseLogin(needed);
    }
  }
}
