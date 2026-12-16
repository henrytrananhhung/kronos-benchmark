import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { ApplicationsService } from '../../../../core/services/applications.service';
import { toApiError } from '../../../../core/services/api-error';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { IntegrationExample } from '../../../../shared/models/application.model';
import { ManagementCall } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';

interface Instructions {
  title: string;
  purpose: string;
  rules: string[];
}

/** The first rule of the seed for business APIs that need no login. */
const WITHOUT_LOGIN =
  'Each user has an own vehicle and money in the account. Your business APIs need no login, so leave out "headers" and "credentialsExpireAt" in the example below.';

const INSTRUCTIONS: Record<ManagementCall, Instructions> = {
  seed: {
    title: 'Seed: creates the test data',
    purpose:
      'Kronos calls it before each test, page by page. It creates test users and 80 parking spaces and returns them.',
    rules: [
      'Each user has an own vehicle, money in the account and a login that works until credentialsValidUntil.',
      'The same batchId and offset return the same users again.',
      'Every page lists the same 80 spaces, numbered 1 to 80. All are free on the booking date.',
      'Booking is open for this test at any time of day. Official benchmarks need a price of USD 10.',
      'Put everything that your own APIs need, such as a vehicle ID, under "data" of the user.',
    ],
  },
  audit: {
    title: 'Audit: reports what is stored',
    purpose:
      'Kronos calls it after each test and compares the facts with the answers that your users got. The format is the same for every application.',
    rules: [
      'Kronos asks for "status" until "settled" is true. Then it reads "reservations", "charges" and "accounts".',
      'Read the facts from your database, never from a cache. Report facts, not a verdict.',
      'Amounts are whole cents: 1000 means USD 10.00.',
      'You do not store something? Say UNAVAILABLE under "evidence". Never invent records.',
      'More records than "limit"? Return a "nextCursor". Kronos sends it back as "cursor".',
    ],
  },
  cleanup: {
    title: 'Cleanup: removes the test data',
    purpose: 'Kronos calls it after each test. The format is the same for every application.',
    rules: [
      'Remove only the data of this batchId: records, cache entries and waiting messages.',
      'Still working? Answer IN_PROGRESS, and Kronos asks again.',
      'A batch that does not exist is also CLEAN. Never reset the whole database.',
    ],
  },
};
const SECTIONS: Record<string, string> = {
  status: 'Status',
  reservations: 'Reservations',
  charges: 'Charges',
  accounts: 'Accounts',
};

/** What one of the three endpoints receives and has to answer, ready to copy. */
@Component({
  selector: 'kronos-endpoint-instructions',
  imports: [CopyBlockComponent, MatButtonToggleModule, MessageComponent],
  templateUrl: './endpoint-instructions.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class EndpointInstructionsComponent {
  readonly call = input.required<ManagementCall>();

  /** Path and login come from the open application. Without one, the standard ones are shown. */
  private readonly store = inject(ConfigurationStore);
  private readonly path = computed(() => this.store.textAt(['managementPaths', this.call()]));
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
  private readonly examples = signal<IntegrationExample[]>([]);
  protected readonly problem = signal<string | null>(null);
  protected readonly section = signal('status');

  protected readonly instructions = computed(() => {
    const instructions = INSTRUCTIONS[this.call()];
    return this.call() === 'seed' && !this.store.needsLogin()
      ? { ...instructions, rules: [WITHOUT_LOGIN, ...instructions.rules.slice(1)] }
      : instructions;
  });
  protected readonly sections = computed(() =>
    this.examples()
      .filter((example) => example.call === this.call() && example.section !== null)
      .map(({ section }) => ({ id: section!, label: SECTIONS[section!] ?? section! })),
  );
  protected readonly example = computed(() =>
    this.examples().find(
      (example) =>
        example.call === this.call() &&
        (example.section === null || example.section === this.section()),
    ),
  );
  protected readonly request = computed(() => {
    const example = this.example();
    return example
      ? [
          `POST ${this.path() || example.path}`,
          ...this.keyHeader(),
          'X-Kronos-Contract-Version: 1',
          'Content-Type: application/json',
          'Accept: application/json',
          '',
          example.request,
        ].join('\n')
      : '';
  });

  constructor() {
    inject(ApplicationsService)
      .integrationExamples()
      .subscribe({
        next: (examples) => this.examples.set(examples),
        error: (error: unknown) => this.problem.set(toApiError(error).message),
      });
  }
}
