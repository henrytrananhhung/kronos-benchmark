import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { OperationName, operationOf } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { fieldsIn } from '~/features/application/utils/answer-fields';
import { parseForDisplay } from '~/features/application/utils/json-document';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';
import { sampleName } from '../response-cases/response-cases.component';

/** Where Kronos finds the ID of a reservation or deposit, so that it can match each request with the audit. */
@Component({
  selector: 'kronos-request-id',
  imports: [MatFormFieldModule, MatInputModule, MatSelectModule, PointerFieldComponent],
  templateUrl: './request-id.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class RequestIdComponent {
  protected readonly store = inject(ConfigurationStore);

  readonly operation = input.required<OperationName>();
  /** Whether the API accepts requests for later, so that only the ID leads to their result. */
  readonly needed = input(false);

  protected readonly path = computed(() => ['operations', this.operation(), 'correlation']);
  protected readonly noun = computed(() => operationOf(this.operation()).record?.noun ?? '');
  protected readonly source = computed(() => this.store.textAt([...this.path(), 'from']) || 'none');
  /** Fields of the pasted example of a successful response. */
  protected readonly fields = computed(() =>
    fieldsIn(
      parseForDisplay(
        this.store.caseSamples()[sampleName(this.operation(), 'SUCCESS')] ??
          this.store.samples()[this.operation()],
      ),
    ),
  );
  protected readonly problem = computed(
    () =>
      this.store.issueAt(this.path()) ??
      this.store.issueAt([...this.path(), 'path']) ??
      this.store.issueAt([...this.path(), 'name']),
  );

  protected change(from: string): void {
    // The field or header is left out until somebody names it, so that nothing is guessed.
    if (from === 'none') {
      this.store.remove(this.path());
    } else {
      this.store.set(this.path(), { from });
    }
  }

  protected setPath(pointer: string): void {
    this.store.setText([...this.path(), 'path'], pointer);
  }

  protected setHeader(name: string): void {
    this.store.setText([...this.path(), 'name'], name.trim());
  }
}
