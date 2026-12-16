import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ManagementCall } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { JsonPath } from '../../utils/json-document';
import { EndpointInstructionsComponent } from '../endpoint-instructions/endpoint-instructions.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

const LOCALHOST = /^(https?:\/\/)(localhost|127\.0\.0\.1)(?=[:/]|$)/i;

/** Step 1: where the application is, and how Kronos logs in to its three test endpoints. */
@Component({
  selector: 'kronos-connection-section',
  imports: [
    EndpointInstructionsComponent,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    StepBarComponent,
  ],
  templateUrl: './connection-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
})
export class ConnectionSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  protected readonly ID = ['application', 'id'];
  protected readonly NAME = ['application', 'name'];
  protected readonly BASE_URL = ['application', 'baseUrl'];
  protected readonly KEY_HEADER = ['managementAuth', 'header'];

  protected readonly endpoints: { name: ManagementCall; label: string }[] = [
    { name: 'seed', label: 'Seed: creates the test data' },
    { name: 'audit', label: 'Audit: reports what is stored' },
    { name: 'cleanup', label: 'Cleanup: removes the test data' },
  ];

  protected readonly changingId = signal(false);
  protected readonly authType = computed(() => this.store.textAt(['managementAuth', 'type']));
  protected readonly localhost = computed(() => LOCALHOST.test(this.store.textAt(this.BASE_URL)));
  /** A key that was entered for another address is worthless. */
  protected readonly keyOutdated = computed(
    () => this.store.summary()?.keySaved === true && !this.store.keySaved(),
  );
  protected readonly ownPaths = computed(
    () => Object.keys(this.store.valueAt(['managementPaths']) ?? {}).length > 0,
  );
  protected readonly pathProblem = computed(() =>
    this.endpoints.some(({ name }) => this.store.issueAt(this.pathOf(name)) !== null),
  );

  protected pathOf(name: ManagementCall): JsonPath {
    return ['managementPaths', name];
  }

  /** The ID follows the name until the application is saved, or until somebody writes an own ID. */
  protected changeName(name: string): void {
    const id = this.store.textAt(this.ID);
    const follows =
      this.store.summary() === null &&
      (id === '' || id === this.flow.freeId(this.store.textAt(this.NAME)));
    this.store.setText(this.NAME, name);
    if (follows) {
      this.store.setText(this.ID, this.flow.freeId(name));
    }
  }

  protected useHostAddress(): void {
    const address = this.store.textAt(this.BASE_URL);
    this.store.set(this.BASE_URL, address.replace(LOCALHOST, '$1host.docker.internal'));
  }

  /** An empty path means the standard one. */
  protected changePath(name: ManagementCall, text: string): void {
    const path = text.trim();
    if (path === '' || path === '/api/' + name) {
      this.store.remove(this.pathOf(name), true);
    } else {
      this.store.set(this.pathOf(name), path.startsWith('/') ? path : '/' + path);
    }
  }

  /** The header has no default, because only the team knows its name. */
  protected changeAuthType(type: string): void {
    this.store.set(['managementAuth'], { type });
  }
}
