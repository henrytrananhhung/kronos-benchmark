import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { JsonEditorComponent } from '../../../../shared/components/json-editor/json-editor.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { OperationName } from '../../models/preview.model';
import { ConfigurationStore } from '../../services/configuration.store';
import { fieldsIn, firstItem, listsIn } from '../../utils/answer-fields';
import { JsonValue, parseForDisplay } from '../../utils/json-document';
import { ConditionsComponent } from '../conditions/conditions.component';
import { FieldMappingComponent } from '../field-mapping/field-mapping.component';
import { OutcomeRulesComponent } from '../outcome-rules/outcome-rules.component';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { TemplateTextComponent } from '../template-text/template-text.component';

const EXPLANATIONS: Record<OperationName, string> = {
  reserve: 'A test user reserves one parking space. The request has to say which space.',
  spaces: 'A test user looks at the parking spaces. One answer has to contain all of them.',
  deposit: 'A test user adds money to the account. The request has to contain the amount.',
};

/** One business API: its request, and what its answers mean. */
@Component({
  selector: 'kronos-operation-section',
  imports: [
    ConditionsComponent,
    FieldMappingComponent,
    JsonEditorComponent,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MessageComponent,
    OutcomeRulesComponent,
    PointerFieldComponent,
    RequestPreviewComponent,
    TemplateTextComponent,
  ],
  templateUrl: './operation-section.component.html',
  styleUrl: './operation-section.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OperationSectionComponent {
  protected readonly store = inject(ConfigurationStore);

  readonly operation = input.required<OperationName>();

  protected readonly methods = ['GET', 'POST', 'PUT', 'PATCH'];
  protected readonly explanation = computed(() => EXPLANATIONS[this.operation()]);
  protected readonly root = computed(() => ['operations', this.operation()]);
  protected readonly method = computed(() => this.store.textAt(this.at('method')));
  protected readonly hasBody = computed(() => this.store.valueAt(this.at('body')) !== undefined);
  protected readonly variables = computed(() => this.store.variables(this.operation()));
  protected readonly json = computed(() =>
    JSON.stringify(this.store.valueAt(this.root()) ?? {}, null, 2),
  );

  private readonly answer = computed(() => parseForDisplay(this.store.samples()[this.operation()]));
  protected readonly fields = computed(() => fieldsIn(this.answer()));
  protected readonly lists = computed(() => listsIn(this.answer()));
  protected readonly itemFields = computed(() =>
    fieldsIn(firstItem(this.answer(), this.store.textAt(this.at('board', 'items')))),
  );

  protected readonly correlation = computed(
    () => this.store.textAt(this.at('correlation', 'from')) || 'none',
  );

  protected at(...names: string[]): string[] {
    return [...this.root(), ...names];
  }

  protected changeCorrelation(from: string): void {
    const start: Record<string, JsonValue> = {
      request: { from },
      'response.body': { from, path: '/id' },
      'response.header': { from, name: 'X-Request-Id' },
    };
    if (from === 'none') {
      this.store.remove(this.at('correlation'));
    } else {
      this.store.set(this.at('correlation'), start[from]);
    }
  }
}
