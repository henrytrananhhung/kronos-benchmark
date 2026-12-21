import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { GuideSectionId, guideTitle } from '../../../../shared/utils/guide-sections';

interface Problem {
  /** The beginning of the real message of the worker or the portal. */
  message: string;
  cause: string;
  action: string;
  section: GuideSectionId;
}

const GROUPS: { title: string; when: string; entries: Problem[] }[] = [
  {
    title: 'Kronos cannot reach your application',
    when: 'Nothing was measured. These messages appear in the first seconds.',
    entries: [
      {
        message: 'The host X cannot be found',
        cause: 'A typing error in the base URL, or a name that exists only in your network.',
        action: 'Check the base URL in the step “Connection”.',
        section: 'before-you-begin',
      },
      {
        message: '/api/seed cannot be reached (ConnectException)',
        cause:
          'The application is not running, listens on another port, or the base URL says “localhost”.',
        action:
          'Start the application. On the same computer, use the host name host.docker.internal.',
        section: 'before-you-begin',
      },
      {
        message: 'The host X points to a private address',
        cause: 'This Kronos accepts only public addresses.',
        action: 'Ask the person who runs Kronos, or use a public test address.',
        section: 'before-you-begin',
      },
      {
        message: '/api/seed did not answer in time',
        cause: 'No response within 60 seconds, three times.',
        action:
          'Create only the users of one page, and return the same page quickly when it is asked for again.',
        section: 'management-api',
      },
      {
        message: 'No worker is running',
        cause: 'The part of Kronos that sends requests is not started.',
        action: 'Run: docker compose up -d runner',
        section: 'references',
      },
    ],
  },
  {
    title: 'Authentication',
    when: 'Kronos stops at once and does not try again.',
    entries: [
      {
        message: '/api/seed refused the management key (HTTP 401)',
        cause: 'The key in Kronos and the key in your application are different.',
        action: 'Enter the key again in the step “Connection”, and check the name of the header.',
        section: 'authentication',
      },
      {
        message: '/api/seed wants a login (HTTP 401), but the configuration says …',
        cause: 'The setup says “None”, but your application, or a gateway before it, wants a key.',
        action: 'Choose in the step “Connection” how the key is sent, or remove the check.',
        section: 'authentication',
      },
      {
        message: 'There is no management key for …',
        cause: 'No key is saved, or the base URL has changed since.',
        action: 'Enter the key in the step “Connection”.',
        section: 'authentication',
      },
      {
        message: 'User X has no login header',
        cause: 'The setup says that your business APIs need a login, but Seed returned none.',
        action: 'Return “headers” for each user, or choose “no login” in the step “Test data”.',
        section: 'authentication',
      },
      {
        message: 'User X has the same login data as another user',
        cause: 'Seed returned one login for several users.',
        action: 'Create an own login for each user.',
        section: 'seed',
      },
      {
        message: 'The login data expires at … but is needed until …',
        cause: 'The logins end before the test does.',
        action: 'Make them valid until credentialsValidUntil of the Seed request, or longer.',
        section: 'seed',
      },
    ],
  },
  {
    title: 'Seed',
    when: 'Seed answered, but the test cannot use the data. No load was sent.',
    entries: [
      {
        message: '/api/seed answered with HTTP 409: SPACES_NOT_FREE',
        cause: 'Your application says that somebody else has reserved spaces on this day.',
        action: 'Choose another booking date, or an environment that nobody else uses.',
        section: 'seed',
      },
      {
        message: 'The seed answer breaks the contract at …',
        cause:
          'A field of the standard format is missing or has another type. The message names the place.',
        action: 'Compare your response with the complete example.',
        section: 'seed',
      },
      {
        message: 'The seed mapping … points to …, but the answer has no such value',
        cause: 'With a custom format: a field that you connected is not in the response.',
        action: 'Paste a current response in the step “Test data” and choose the field again.',
        section: 'formats',
      },
      {
        message: 'Asked for N users, but got M',
        cause: 'Seed ignores “count”, or returns all users in every call.',
        action: 'Return exactly “count” users, beginning after “offset” users.',
        section: 'seed',
      },
      {
        message: 'Exactly 80 spaces with different IDs are needed, but the seed has …',
        cause: 'Spaces are missing or repeated.',
        action: 'Return all 80 spaces in each call.',
        section: 'seed',
      },
      {
        message: 'The space numbers must be 1 to 80, each exactly once',
        cause: 'Your numbers begin with 0, have letters, or repeat on each floor.',
        action: 'Return a number from 1 to 80 for the test. Your own ID can stay as it is.',
        section: 'seed',
      },
      {
        message: 'The parking spaces differ between seed pages',
        cause: 'Seed creates new spaces in each call.',
        action: 'Create them once for a batch, and return the same list, date and price again.',
        section: 'seed',
      },
      {
        message: 'User X cannot pay for a reservation. The price is …',
        cause: 'The balance is too small, or dollars and cents are mixed up.',
        action: 'Check “Amounts” in the step “Test data”: USD 10 is either 10 or 1000.',
        section: 'formats',
      },
      {
        message: 'The official presets need a price of USD 10.00',
        cause: 'Another price or currency. It is allowed in a trial, but not in an official run.',
        action: 'Set the price of the test environment to USD 10.',
        section: 'benchmarks',
      },
      {
        message: 'Booking is not open for this batch',
        cause: 'booking.open is false, for example because it is evening.',
        action: 'Open the booking for test batches at any time of day.',
        section: 'seed',
      },
    ],
  },
  {
    title: 'View the spaces',
    when: 'Kronos reads your parking spaces before the load.',
    entries: [
      {
        message: 'The parking board does not show N of the seeded spaces',
        cause:
          'The response has only a part of the spaces, or the space ID is another one than in Seed.',
        action:
          'Check the list and the space ID of “View the spaces” in the step “Business APIs”. Return all spaces in one response.',
        section: 'business-apis',
      },
      {
        message: 'N spaces are already reserved before the test on the parking board',
        cause: 'Old data, another date, or the rule for a reserved space is the wrong way round.',
        action:
          'Check which value means “reserved”, and that the request asks for the booking date.',
        section: 'business-apis',
      },
      {
        message: 'The parking board answered with HTTP N',
        cause: 'A wrong path, or the request has no login or user.',
        action: 'Compare the preview in the step “Review” with a request that works.',
        section: 'business-apis',
      },
    ],
  },
  {
    title: 'After the load',
    when: 'The requests were sent. The result is “fail” or “incomplete”.',
    entries: [
      {
        message: 'Many errors, although the application works',
        cause:
          'A response that no rule describes counts as an error. Often the refusal “space taken” is missing.',
        action: 'Describe this response in the step “Business APIs”, under responses.',
        section: 'business-apis',
      },
      {
        message: 'The application did not finish its work in time',
        cause: 'Audit said “settled: false” for 120 seconds.',
        action:
          'Check that waiting work really ends, and that settled becomes true when nothing is left.',
        section: 'audit',
      },
      {
        message: 'The audit repeats a cursor in section …',
        cause: 'Two pages have the same nextCursor, so the end is never reached.',
        action: 'Return null on the last page, and a new text on every other one.',
        section: 'audit',
      },
      {
        message: 'A broken rule about reservations or money',
        cause:
          'Either your application has an error, or Audit reports something else than what is stored.',
        action:
          'Look up the named user or space in your database. Compare it with the response of Audit.',
        section: 'reports',
      },
      {
        message: 'Workload target not reached',
        cause:
          'Kronos dropped planned operations: too few virtual users, or the computer that sends the load is too busy. The result stands; the shortfall is shown with its size.',
        action: 'Increase the virtual users, or close other programs. It is not your application.',
        section: 'benchmarks',
      },
      {
        message: 'Needs review: the evidence of the load is incomplete',
        cause:
          'Operations are missing that k6 did not report as dropped, or k6 left no summary. Often the computer that sends the load ran out of memory or was stopped.',
        action:
          'Read the load generator in the report, then repeat the run. It is not your application.',
        section: 'benchmarks',
      },
    ],
  },
  {
    title: 'Cleanup',
    when: 'Test data is still there, so the new benchmark of this application or at this address does not start.',
    entries: [
      {
        message: 'The cleanup did not finish within 40 s',
        cause: 'Cleanup answers IN_PROGRESS for too long.',
        action: 'Remove the data of one batch faster, for example with an index on the batch ID.',
        section: 'cleanup',
      },
      {
        message: 'The cleanup answered CLEAN, but the audit still shows data or work',
        cause: 'Some records stay, or Audit reads a cache.',
        action: 'Delete everything with this batch ID, also cache entries and waiting messages.',
        section: 'cleanup',
      },
      {
        message: 'The earlier batch … could not be cleaned up',
        cause: 'Cleanup failed, or the path or the key has changed since.',
        action:
          'Repair Cleanup, then click “Try again” at the run. If it still fails, remove only the data of that batch in your own application, database and cache, and try again: only a confirmed cleanup closes the batch.',
        section: 'cleanup',
      },
    ],
  },
];

/** Section "Troubleshooting" of the Integration Guide, with the real messages of the worker. */
@Component({
  selector: 'kronos-guide-troubleshooting',
  imports: [MessageComponent, RouterLink],
  templateUrl: './guide-troubleshooting.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideTroubleshootingComponent {
  protected readonly groups = GROUPS;
  protected readonly titleOf = guideTitle;
}
