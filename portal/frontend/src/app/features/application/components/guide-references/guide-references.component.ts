import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';

const RUN = 'docker compose run --rm worker run --config /configs/my-app.json';

/** Section "Technical references" of the Integration Guide. */
@Component({
  selector: 'kronos-guide-references',
  imports: [CopyBlockComponent, MatButtonModule, MessageComponent],
  templateUrl: './guide-references.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideReferencesComponent {
  protected readonly files = [
    { path: 'README.md', use: 'See which example is complete and which one is shortened' },
    {
      path: 'openapi/management-api.yaml',
      use: 'Read or import the exact definition of Seed, Audit and Cleanup (OpenAPI 3.1)',
    },
    {
      path: 'schemas/management-api.schema.json',
      use: 'Check the messages of Seed, Audit and Cleanup in your own tests (JSON Schema)',
    },
    {
      path: 'schemas/participant-configuration.schema.json',
      use: 'Check a Kronos configuration file',
    },
    { path: 'examples/seed-responses/', use: 'Compare your Seed response' },
    { path: 'examples/management-answers/', use: 'Compare your Audit and Cleanup responses' },
    { path: 'examples/*.json', use: 'Import a complete Kronos configuration and change it' },
  ];
  protected readonly trial = `${RUN} --preset trial`;
  protected readonly sustained = `${RUN} --preset sustained --executions 2 --mix 80,10,10 --pre-allocated-vus 3000 --max-vus 5000`;
}
