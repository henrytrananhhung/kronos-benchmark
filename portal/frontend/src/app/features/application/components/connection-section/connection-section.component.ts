import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { toApiError } from '../../../../core/services/api-error';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import { ManagementCall } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { JsonPath } from '../../utils/json-document';

/** Where the application is, how Kronos logs in there, and the unit of amounts. */
@Component({
  selector: 'kronos-connection-section',
  imports: [
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    StatusIndicatorComponent,
  ],
  templateUrl: './connection-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConnectionSectionComponent {
  protected readonly store = inject(ConfigurationStore);

  protected readonly ID = ['application', 'id'];
  protected readonly NAME = ['application', 'name'];
  protected readonly BASE_URL = ['application', 'baseUrl'];
  protected readonly CURRENCY = ['money', 'currency'];
  protected readonly DECIMALS = ['money', 'decimals'];
  protected readonly UNIT = ['money', 'unit'];
  protected readonly KEY_HEADER = ['managementAuth', 'header'];

  protected readonly endpoints: { name: ManagementCall; label: string; purpose: string }[] = [
    { name: 'seed', label: 'Seed', purpose: 'creates the test users and spaces' },
    { name: 'audit', label: 'Audit', purpose: 'reports what is stored after the test' },
    { name: 'cleanup', label: 'Cleanup', purpose: 'removes the test data' },
  ];

  protected readonly authType = computed(() => this.store.textAt(['managementAuth', 'type']));
  protected readonly decimals = computed(() => this.store.valueAt(this.DECIMALS));
  protected readonly localhost = computed(() =>
    /^https?:\/\/(localhost|127\.0\.0\.1)\b/i.test(this.store.textAt(this.BASE_URL)),
  );
  /** The key belongs to the saved address. */
  protected readonly keyNeedsSaving = computed(
    () =>
      this.store.summary() === null ||
      this.store.summary()?.baseUrl !== this.store.textAt(this.BASE_URL) ||
      this.store.summary()?.id !== this.store.textAt(this.ID),
  );
  protected readonly keyProblem = signal<string | null>(null);
  protected readonly savingKey = signal(false);

  protected pathOf(name: ManagementCall): JsonPath {
    return ['managementPaths', name];
  }

  /** An empty path means the standard one. */
  protected changePath(name: ManagementCall, text: string): void {
    const path = text.trim();
    if (path === '') {
      this.store.remove(this.pathOf(name), true);
    } else {
      this.store.set(this.pathOf(name), path.startsWith('/') ? path : '/' + path);
    }
  }

  protected changeAuthType(type: string): void {
    this.store.set(
      ['managementAuth'],
      type === 'API_KEY' ? { type, header: 'X-Benchmark-Key' } : { type },
    );
  }

  protected changeDecimals(field: HTMLInputElement): void {
    const decimals = Number(field.value);
    if (field.value !== '' && Number.isInteger(decimals)) {
      this.store.set(this.DECIMALS, decimals);
    } else {
      field.value = String(this.decimals() ?? '');
    }
  }

  protected saveKey(field: HTMLInputElement): void {
    this.savingKey.set(true);
    this.keyProblem.set(null);
    this.store.saveKey(field.value).subscribe({
      next: () => {
        field.value = '';
        this.savingKey.set(false);
      },
      error: (error: unknown) => {
        this.keyProblem.set(toApiError(error).message);
        this.savingKey.set(false);
      },
    });
  }
}
