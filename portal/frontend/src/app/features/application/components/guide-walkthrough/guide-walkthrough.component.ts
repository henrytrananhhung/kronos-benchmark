import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Section "Complete walkthrough" of the Integration Guide: one application from the start to its first report. */
@Component({
  selector: 'kronos-guide-walkthrough',
  imports: [RouterLink],
  templateUrl: './guide-walkthrough.component.html',
  styleUrl: './guide-walkthrough.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideWalkthroughComponent {
  protected readonly steps = [
    {
      title: 'Prepare a test environment',
      what: 'CityPark starts a second copy of its application with its own database. No real customers, no real money.',
      done: 'Kronos can reach its address.',
      link: 'Before you begin',
      route: '/my-app/guide/before-you-begin',
    },
    {
      title: 'Add Seed',
      what: 'The team copies the request and the response from this guide and implements POST /api/seed: it creates the users of one page and 80 spaces, and returns them.',
      done: 'The same request returns the same users twice.',
      link: 'Seed: request, response and rules',
      route: '/my-app/guide/seed',
    },
    {
      title: 'Add Audit and Cleanup',
      what: 'POST /api/audit reports what is stored for a batch. POST /api/cleanup removes the batch.',
      done: 'After Cleanup, Audit shows only zeros.',
      link: 'Audit: request, responses and rules',
      route: '/my-app/guide/audit',
    },
    {
      title: 'Step “Connection” in Kronos',
      what: 'Under My App, choose “Connect an application”. Enter the name and the base URL, and how Seed, Audit and Cleanup are protected. CityPark uses a management key.',
      done: 'The step has a green check mark.',
      link: 'Authentication',
      route: '/my-app/guide/authentication',
    },
    {
      title: 'Step “Test data”',
      what: 'CityPark chooses the standard format, says that amounts are in dollars, and that its business APIs need a login. There is nothing to map.',
      done: 'The step has a green check mark. Pasting one Seed response is optional, and makes the previews real.',
      link: 'Standard or custom format',
      route: '/my-app/guide/formats',
    },
    {
      title: 'Step “Business APIs”',
      what: 'For each of the three APIs, paste a request that works today. Connect its fields with values, such as vehicleId with “Vehicle ID”. Then say what the responses mean: 201 is a success, 409 with the code SPACE_ALREADY_RESERVED means that the space is taken.',
      done: 'All three APIs show a request and the meaning of the responses.',
      link: 'Business APIs',
      route: '/my-app/guide/business-apis',
    },
    {
      title: 'Step “Review”',
      what: 'Kronos shows what is missing and which requests it would send. Compare the requests with your API documentation. Nothing has been sent so far.',
      done: 'The setup is complete, and the previews look right.',
      link: 'What happens in a test',
      route: '/my-app/guide/overview',
    },
    {
      title: 'Step “Integration trial”',
      what: 'Press “Start the trial”. Now Kronos calls the application for the first time: Seed, a few hundred requests in 15 seconds and Audit. The test data stays for investigation.',
      done: 'The trial has passed. If not, its findings say what did not fit.',
      link: 'Integration trial',
      route: '/my-app/guide/trial',
    },
    {
      title: 'Correct and repeat',
      what: 'Most first trials find something: a wrong field, a response without a rule, a total that does not fit. Change the setup or the application, and start again. Kronos asks to clean up the test data of the last trial first, and starts once it is gone.',
      done: null,
      link: 'Troubleshooting',
      route: '/my-app/guide/troubleshooting',
    },
    {
      title: 'Run a benchmark',
      what: 'Under Run Benchmark, choose the application and the official race, the official sustained load, or a custom benchmark.',
      done: 'The progress shows all stages as done.',
      link: 'Official and custom benchmarks',
      route: '/my-app/guide/benchmarks',
    },
    {
      title: 'Read the report',
      what: 'The report says whether a rule was broken, how fast the application answered, and whether the result is provisional.',
      done: null,
      link: 'Understanding reports',
      route: '/my-app/guide/reports',
    },
  ];

  protected readonly entries = [
    { step: 'Connection', field: 'Application name', value: 'CityPark' },
    { step: 'Connection', field: 'Base URL', value: 'https://parking-test.example.com' },
    {
      step: 'Connection',
      field: 'Key is sent in',
      value: 'Authorization header, and the key that CityPark has chosen',
    },
    {
      step: 'Connection',
      field: 'Paths of Seed, Audit and Cleanup',
      value: 'Empty, because CityPark uses the standard paths',
    },
    { step: 'Test data', field: 'Format of your Seed API', value: 'Kronos standard format' },
    { step: 'Test data', field: 'Amounts of money', value: 'Dollars: USD 10 is written as 10' },
    { step: 'Test data', field: 'Login of your business APIs', value: 'Yes' },
    {
      step: 'Business APIs',
      field: 'Reserve a space',
      value: 'POST /api/reservations with vehicleId and spaceId',
    },
    { step: 'Business APIs', field: 'View the spaces', value: 'GET /api/spaces' },
    {
      step: 'Business APIs',
      field: 'Deposit money',
      value: 'POST /api/wallet/deposits with amount',
    },
  ];
}
