import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageComponent } from '~/shared/components/message/message.component';

/** Section "What Kronos does" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-overview',
  imports: [MessageComponent, RouterLink],
  templateUrl: './guide-overview.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideOverviewComponent {
  protected readonly steps: { name: string; what: string; calls: string | null }[] = [
    {
      name: 'Check',
      what: 'Kronos reads the saved setup and checks it.',
      calls: null,
    },
    {
      name: 'Seed',
      what: 'Your application creates test users and 80 parking spaces and returns them.',
      calls: 'Seed, once for each 250 users',
    },
    {
      name: 'Look at the spaces',
      what: 'Kronos checks that all 80 spaces are there and free.',
      calls: 'your API “View the spaces”, once',
    },
    {
      name: 'Prepare',
      what: 'Kronos writes every request in advance, from the users and spaces that Seed returned.',
      calls: null,
    },
    {
      name: 'Warm-up',
      what: 'Reads of the parking spaces open the connections. They change nothing and are not measured.',
      calls: '“View the spaces”',
    },
    {
      name: 'Measured load',
      what: 'The test users reserve, read the spaces and deposit money. Your answers are recorded.',
      calls: 'your three business APIs',
    },
    {
      name: 'Audit',
      what: 'Your application reports what is stored now. Kronos also reads the spaces again.',
      calls: 'Audit, page by page, and “View the spaces”',
    },
    {
      name: 'Verify',
      what: 'Kronos compares the answers of step 6 with the facts of step 7.',
      calls: null,
    },
    { name: 'Report', what: 'The result appears under Reports.', calls: null },
    {
      name: 'Cleanup',
      what: 'Your application removes the test data. That of the last execution stays for investigation, whatever the result was, until you click “Clean up”.',
      calls: 'Cleanup, then one Audit that has to show zeros',
    },
  ];
}
