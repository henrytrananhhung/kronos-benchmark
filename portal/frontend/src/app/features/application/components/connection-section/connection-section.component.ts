import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ManagementCall } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { JsonPath } from '../../utils/json-document';
import { sectionState, StepState } from '../../utils/setup';
import { PanelState, SetupPanelComponent } from '../setup-panel/setup-panel.component';
import { EndpointInstructionsComponent } from '../endpoint-instructions/endpoint-instructions.component';
import { StepIntroComponent } from '../step-intro/step-intro.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

type Section = 'application' | 'authentication' | 'endpoints' | 'help';

const LOCALHOST = /^(https?:\/\/)(localhost|127\.0\.0\.1)(?=[:/]|$)/i;
/** An https address of this computer, which usually has a self-signed or development certificate. */
const HTTPS_HERE = /^https:\/\/(localhost|127\.0\.0\.1|host\.docker\.internal)(?=[:/]|$)/i;

/** Step 1: where the application is, and how its three test endpoints are protected. */
@Component({
  selector: 'kronos-connection-section',
  imports: [
    EndpointInstructionsComponent,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    SetupPanelComponent,
    StepBarComponent,
    StepIntroComponent,
  ],
  templateUrl: './connection-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class ConnectionSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);

  protected readonly ID = ['application', 'id'];
  protected readonly NAME = ['application', 'name'];
  protected readonly BASE_URL = ['application', 'baseUrl'];
  protected readonly KEY_HEADER = ['managementAuth', 'header'];

  protected readonly endpoints: { name: ManagementCall; label: string }[] = [
    { name: 'seed', label: 'Seed: creates test data' },
    { name: 'audit', label: 'Audit: reports stored facts' },
    { name: 'cleanup', label: 'Cleanup: removes test data' },
  ];

  protected readonly changingId = signal(false);

  /** What each section still needs. The findings come from the backend; the key is checked here, because it is stored apart. */
  private readonly points = computed(() => this.store.openPoints());
  protected readonly applicationState = computed(() =>
    this.withEmpty(sectionState(this.points(), ['/application']), [
      this.store.textAt(this.NAME),
      this.store.textAt(this.BASE_URL),
    ]),
  );
  protected readonly authenticationState = computed(() => {
    const state = sectionState(this.points(), ['/managementAuth']);
    const keyMissing = !this.store.keyReady() && this.store.pendingKey() === '';
    if (state.kind === 'done' && keyMissing) {
      return { kind: 'open', label: 'Key missing' } satisfies StepState;
    }
    return state;
  });
  protected readonly endpointsState = computed<StepState>(() => {
    const state = sectionState(this.points(), ['/managementPaths']);
    return state.kind === 'done' ? { kind: 'done', label: 'Optional' } : state;
  });

  /** One section is open at a time. At first, it is the first one with something left to do. */
  protected readonly expanded = linkedSignal<number, Section | null>({
    source: this.store.session,
    computation: () =>
      untracked(() =>
        this.applicationState().kind !== 'done'
          ? 'application'
          : this.authenticationState().kind !== 'done'
            ? 'authentication'
            : null,
      ),
  });

  protected readonly applicationSummary = computed(
    () =>
      [this.store.textAt(this.NAME), this.store.textAt(this.BASE_URL)]
        .filter(Boolean)
        .join(' · ') || 'Name and base URL',
  );
  protected readonly authenticationSummary = computed(() => {
    if (!this.store.needsKey()) {
      return 'None: Kronos sends no management key';
    }
    const sent =
      this.authType() === 'API_KEY'
        ? `Header ${this.store.textAt(this.KEY_HEADER) || '…'}`
        : 'Authorization: Bearer';
    const key = this.store.keySaved()
      ? 'key saved'
      : this.keyOutdated() && this.store.pendingKey() === ''
        ? 'enter the key again for the new base URL'
        : this.store.pendingKey() !== ''
          ? 'key entered, saved with the draft'
          : 'no key yet';
    return `${sent} · ${key}`;
  });
  protected readonly endpointsSummary = computed(
    () =>
      'POST ' +
      this.endpoints
        .map(({ name }) => this.store.textAt(this.pathOf(name)) || `/api/${name}`)
        .join(', '),
  );

  protected toggle(section: Section): void {
    this.expanded.update((open) => (open === section ? null : section));
  }

  protected panelState(state: StepState): PanelState {
    return state.kind === 'done' && state.label === 'Optional' ? 'optional' : state.kind;
  }

  /** Before the first findings arrive, an empty field still counts. */
  private withEmpty(state: StepState, required: string[]): StepState {
    const empty = required.filter((text) => text === '').length;
    return state.kind === 'done' && empty > 0 ? { kind: 'open', label: `${empty} to do` } : state;
  }
  protected readonly authType = computed(() => this.store.textAt(['managementAuth', 'type']));
  /** What Kronos sends with the key, in the way of the chosen type. */
  protected readonly keyHeader = computed(() =>
    this.authType() === 'API_KEY'
      ? `${this.store.textAt(this.KEY_HEADER) || 'Header name'}: <management key>`
      : 'Authorization: Bearer <management key>',
  );
  protected readonly localhost = computed(() => LOCALHOST.test(this.store.textAt(this.BASE_URL)));
  protected readonly developmentCertificate = computed(() =>
    HTTPS_HERE.test(this.store.textAt(this.BASE_URL)),
  );
  /** A key that was entered for another address is worthless. */
  protected readonly keyOutdated = computed(
    () =>
      this.store.needsKey() && this.store.summary()?.keySaved === true && !this.store.keySaved(),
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
}
