import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * Which application: its ID in bold, with the target address underneath. On runs and reports both come from the
 * configuration the run was started with.
 */
@Component({
  selector: 'kronos-app-identity',
  templateUrl: './app-identity.component.html',
  styleUrl: './app-identity.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AppIdentityComponent {
  readonly applicationId = input.required<string | null>();
  /** Null or empty: there is no address yet. Undefined: it is not for this reader, so nothing is said about it. */
  readonly baseUrl = input<string | null | undefined>(null);
  /** Shown after the ID when it differs from it. */
  readonly name = input<string | null>(null);

  protected readonly otherName = computed(() => {
    const name = this.name();
    return name && name !== this.applicationId() ? name : null;
  });
}
