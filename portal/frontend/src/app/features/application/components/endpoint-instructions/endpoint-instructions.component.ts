import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { GuideLinkComponent } from '~/shared/components/guide-link/guide-link.component';
import { ManagementCall } from '~/features/application/models/preview.model';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { EndpointExamplesComponent } from '../endpoint-examples/endpoint-examples.component';

interface Instructions {
  purpose: string;
  rules: string[];
}

const LOGIN =
  'Each user has an own vehicle, money in the account and a login that works until credentialsValidUntil.';
const WITHOUT_LOGIN =
  'Each user has an own vehicle and money in the account. Your business APIs need no login, so leave out "headers" and "credentialsExpireAt". Every user still needs an own userId.';

const INSTRUCTIONS: Record<ManagementCall, Instructions> = {
  seed: {
    purpose:
      'Kronos calls it before each test, page by page. It creates test users and 80 parking spaces and returns them.',
    rules: [
      'Return exactly "count" users. The same batchId and offset return the same users again.',
      'Every page lists the same 80 spaces, numbered 1 to 80. All are free on the booking date.',
      'Booking is open for this test at any time of day. Official benchmarks need a price of USD 10.',
      'Put everything that your own APIs need, such as a vehicle ID, under "data" of the user.',
    ],
  },
  audit: {
    purpose:
      'Kronos calls it after each test and compares the facts with the answers that the test users got. The format is the same for every application.',
    rules: [
      'Kronos asks for "status" until "settled" is true. Then it reads the other sections, page by page.',
      'Read the facts from your database, never from a cache. Report facts, not a verdict.',
      'Amounts are whole cents: 1000 means USD 10.00.',
      'You do not store something? Say UNAVAILABLE under "evidence". Never invent records.',
    ],
  },
  cleanup: {
    purpose:
      'Kronos calls it between the executions of a benchmark, after a cancelled run, and when you click “Clean up”: the test data of the last execution stays until then, whatever its result was. The format is the same for every application.',
    rules: [
      'Remove only the data of this batchId: records, cache entries and waiting messages.',
      'Still working? Answer IN_PROGRESS, and Kronos asks again.',
      'A batch that does not exist is also CLEAN. Never reset the whole database.',
    ],
  },
};

/** The short form for the setup pages: purpose, the most important rules, and the messages to copy. */
@Component({
  selector: 'kronos-endpoint-instructions',
  imports: [EndpointExamplesComponent, GuideLinkComponent],
  templateUrl: './endpoint-instructions.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class EndpointInstructionsComponent {
  readonly call = input.required<ManagementCall>();

  private readonly store = inject(ConfigurationStore);
  protected readonly purpose = computed(() => INSTRUCTIONS[this.call()].purpose);
  protected readonly rules = computed(() => {
    const { rules } = INSTRUCTIONS[this.call()];
    return this.call() === 'seed'
      ? [this.store.needsLogin() ? LOGIN : WITHOUT_LOGIN, ...rules]
      : rules;
  });
}
