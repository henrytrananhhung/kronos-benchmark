import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { toApiError } from '~/core/services/api-error';
import { ApplicationsService } from '~/core/services/applications.service';
import { CopyBlockComponent } from '~/shared/components/copy-block/copy-block.component';
import { MessageComponent } from '~/shared/components/message/message.component';
import { IntegrationExample } from '~/shared/models/application.model';
import { ManagementCall } from '~/features/application/models/preview.model';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import {
  AUDIT_REQUEST,
  AUDIT_RESPONSES,
  CLEANUP_REQUEST,
  CLEANUP_RESPONSE,
  SEED_REQUEST,
  SEED_RESPONSE,
} from '~/features/application/utils/management-fields';
import { FieldTableComponent } from '../field-table/field-table.component';

const REQUEST_FIELDS = { seed: SEED_REQUEST, audit: AUDIT_REQUEST, cleanup: CLEANUP_REQUEST };

/** The choices between the usual answer and a special case, by call and section. */
const VARIANTS: Record<string, { id: string | null; label: string }[]> = {
  seed: [
    { id: null, label: 'Business APIs with a login' },
    { id: 'no-login', label: 'Without a login' },
  ],
  'audit status': [
    { id: null, label: 'After the load' },
    { id: 'after-cleanup', label: 'After the cleanup, or unknown batch' },
  ],
  'audit operations': [
    { id: null, label: 'Synchronous application' },
    { id: 'asynchronous', label: 'Asynchronous application' },
  ],
  cleanup: [
    { id: null, label: 'Finished' },
    { id: 'in-progress', label: 'Still working' },
  ],
};

/**
 * What one of the three endpoints receives and has to answer, ready to copy. Address and headers are those of the open
 * application. Without one, the standard ones are shown.
 */
@Component({
  selector: 'kronos-endpoint-examples',
  imports: [CopyBlockComponent, FieldTableComponent, MatButtonToggleModule, MessageComponent],
  templateUrl: './endpoint-examples.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class EndpointExamplesComponent {
  readonly call = input.required<ManagementCall>();
  /** Only the request, only the response, or both. */
  readonly show = input<'both' | 'request' | 'response'>('both');
  /** Whether to explain the fields below the examples. */
  readonly explained = input(false);

  protected readonly store = inject(ConfigurationStore);
  private readonly examples = signal<IntegrationExample[]>([]);
  protected readonly problem = signal<string | null>(null);

  protected readonly sections = Object.keys(AUDIT_RESPONSES);
  protected readonly section = signal('status');
  private readonly place = computed(() =>
    this.call() === 'audit' ? `audit ${this.section()}` : this.call(),
  );
  private readonly chosen = signal<{ place: string; variant: string | null } | null>(null);
  protected readonly variants = computed(() => VARIANTS[this.place()] ?? []);
  /** At first the usual answer, or for Seed the one that fits the open application. */
  protected readonly variant = computed(() => {
    const chosen = this.chosen();
    if (chosen?.place === this.place()) {
      return chosen.variant;
    }
    return this.call() === 'seed' && !this.store.needsLogin() ? 'no-login' : null;
  });
  protected readonly example = computed(() =>
    this.examples().find(
      ({ call, section, variant }) =>
        call === this.call() &&
        section === (call === 'audit' ? this.section() : null) &&
        variant === this.variant(),
    ),
  );

  /** Without management authentication, there is no such header. */
  private readonly keyHeader = computed(() => {
    switch (this.store.textAt(['managementAuth', 'type'])) {
      case 'NONE':
        return [];
      case 'API_KEY':
        return [
          `${this.store.textAt(['managementAuth', 'header']) || 'Your-Header'}: <management key>`,
        ];
      default:
        return ['Authorization: Bearer <management key>'];
    }
  });
  protected readonly head = computed(() => {
    const base = this.store.textAt(['application', 'baseUrl']).replace(/\/$/, '');
    const path = this.store.textAt(['managementPaths', this.call()]) || `/api/${this.call()}`;
    return [
      `POST ${base || 'https://parking.example.com'}${path}`,
      ...this.keyHeader(),
      'X-Kronos-Contract-Version: 1',
      'Content-Type: application/json',
      'Accept: application/json',
    ].join('\n');
  });
  protected readonly requestFields = computed(() => REQUEST_FIELDS[this.call()]);
  protected readonly responseFields = computed(() => {
    const call = this.call();
    return call === 'seed'
      ? SEED_RESPONSE
      : call === 'cleanup'
        ? CLEANUP_RESPONSE
        : AUDIT_RESPONSES[this.section()];
  });

  constructor() {
    inject(ApplicationsService)
      .integrationExamples()
      .subscribe({
        next: (examples) => this.examples.set(examples),
        error: (error: unknown) => this.problem.set(toApiError(error).message),
      });
  }

  protected choose(variant: string | null): void {
    this.chosen.set({ place: this.place(), variant });
  }
}
