import { ChangeDetectionStrategy, Component } from '@angular/core';
import { CopyBlockComponent } from '~/shared/components/copy-block/copy-block.component';
import { MessageComponent } from '~/shared/components/message/message.component';

const RUN = 'docker compose run --rm worker run --config /configs/my-app.json';

/** Section "Technical references (OpenAPI)" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-references',
  imports: [CopyBlockComponent, MessageComponent],
  templateUrl: './guide-references.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideReferencesComponent {
  protected readonly files = [
    { path: 'README.md', use: 'See what is in the ZIP, with rules for a coding agent' },
    {
      path: 'docs/integration-guide.md',
      use: 'Read the whole integration as one text (Markdown), without this website',
    },
    {
      path: 'docs/troubleshooting.md',
      use: 'Find the cause of a message or of an HTTP status, the same texts as under Troubleshooting',
    },
    {
      path: 'docs/workloads.md',
      use: 'Look up the requirements of each benchmark and how a result is judged',
    },
    {
      path: 'contract/README.md',
      use: 'See which example is complete and which one is shortened',
    },
    {
      path: 'contract/openapi/management-api.yaml',
      use: 'Read or import the exact definition of Seed, Audit and Cleanup (OpenAPI 3.1)',
    },
    {
      path: 'contract/schemas/management-api.schema.json',
      use: 'Check the messages of Seed, Audit and Cleanup in your own tests (JSON Schema)',
    },
    {
      path: 'contract/schemas/participant-configuration.schema.json',
      use: 'Check a Kronos configuration file',
    },
    { path: 'contract/examples/seed-responses/', use: 'Compare your Seed response' },
    {
      path: 'contract/examples/management-answers/',
      use: 'Compare your Audit and Cleanup responses',
    },
    {
      path: 'contract/examples/*.json',
      use: 'Import a complete Kronos configuration and change it',
    },
  ];
  protected readonly trial = `${RUN} --preset trial`;
  protected readonly sustained = `${RUN} --preset sustained --executions 2 --mix 80,10,10 --pre-allocated-vus 3000 --max-vus 5000`;
}
