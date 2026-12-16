import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { JsonEditorComponent } from '../../../../shared/components/json-editor/json-editor.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ConfigurationStore } from '../../services/configuration.store';
import { JsonPath, JsonValue } from '../../utils/json-document';
import { standardMapping, toResponse } from '../../utils/kronos-values';
import { FieldMappingComponent } from '../field-mapping/field-mapping.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { SeedMappingComponent } from '../seed-mapping/seed-mapping.component';

/** The fields of the standard request. A custom request starts with them. */
const STANDARD_REQUEST: JsonValue = {
  runId: '{{batch.runId}}',
  batchId: '{{batch.id}}',
  offset: '{{seed.offset}}',
  count: '{{seed.count}}',
  totalUsers: '{{seed.totalUsers}}',
  initialBalance: '{{seed.initialBalance}}',
  requiredSpaces: '{{seed.requiredSpaces}}',
  credentialsValidUntil: '{{seed.credentialsValidUntil}}',
};

/** What Kronos asks the seed endpoint for, and how it reads the answer. */
@Component({
  selector: 'kronos-seed-section',
  imports: [
    FieldMappingComponent,
    JsonEditorComponent,
    MatButtonToggleModule,
    MatCardModule,
    MessageComponent,
    RequestPreviewComponent,
    SeedMappingComponent,
  ],
  templateUrl: './seed-section.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SeedSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  private readonly confirmation = inject(ConfirmationService);

  protected readonly BODY = ['seed', 'request', 'body'];
  protected readonly customRequest = computed(
    () => this.store.valueAt(['seed', 'request']) !== undefined,
  );
  protected readonly sampleProblem = computed(() =>
    this.store.samples().seed.trim() === ''
      ? null
      : (this.store.preview()?.normalized?.problem ?? null),
  );
  protected readonly normalized = computed(() => {
    const normalized = this.store.preview()?.normalized;
    return normalized && !normalized.problem
      ? [
          { title: 'First user', json: normalized.user },
          { title: 'First space', json: normalized.space },
          { title: 'Booking', json: normalized.booking },
        ]
      : [];
  });

  protected changeRequest(custom: boolean): void {
    this.change(['seed', 'request'], custom ? { body: STANDARD_REQUEST } : null);
  }

  protected changeAnswer(custom: boolean): void {
    this.change(
      ['seed', 'response'],
      custom ? toResponse(standardMapping(this.store.seedAnswer())) : null,
    );
  }

  /** Null goes back to the standard format, which removes what was configured. */
  private change(path: JsonPath, value: JsonValue | null): void {
    if (value !== null) {
      this.store.set(path, value);
      return;
    }
    const old = this.store.valueAt(path)!;
    this.confirmation
      .ask({
        title: 'Use the standard format?',
        text: 'Your own format is removed from the configuration.',
        action: 'Use the standard',
        keep: 'Keep my format',
      })
      .subscribe((confirmed) => {
        if (confirmed) {
          this.store.remove(path, true);
        } else {
          this.store.set(path, old);
        }
      });
  }
}
