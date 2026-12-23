import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { OPERATIONS } from '~/shared/models/operations';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { AnswerField, fieldName, shortText } from '~/features/application/utils/answer-fields';
import { isObject, toPointer } from '~/features/application/utils/json-document';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';

/** Fields of users or spaces that only the business requests of this application need. */
@Component({
  selector: 'kronos-extra-fields',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatMenuModule,
    PointerFieldComponent,
  ],
  templateUrl: './extra-fields.component.html',
  styleUrl: './extra-fields.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class ExtraFieldsComponent {
  private readonly store = inject(ConfigurationStore);

  readonly list = input.required<'users' | 'spaces'>();
  /** Fields of one user or one space in the pasted answer. */
  readonly fields = input.required<AnswerField[]>();

  private readonly path = computed(() => ['seed', 'response', this.list(), 'data']);
  protected readonly rows = computed(() => {
    const data = this.store.valueAt(this.path());
    const prefix = this.list() === 'users' ? 'user.data.' : 'space.data.';
    return Object.entries(isObject(data) ? data : {})
      .filter(([name]) => name !== 'initialBalance')
      .map(([name, pointer]) => ({
        name,
        path: [...this.path(), name],
        pointer: String(pointer),
        problem: this.store.issueAt([...this.path(), name]),
        uses: this.store
          .usages()
          .filter(({ variable }) => variable === prefix + name)
          .map(
            ({ operation, place }) =>
              `${OPERATIONS.find((api) => api.name === operation)!.label} (${place})`,
          ),
      }));
  });
  protected readonly addable = computed(() =>
    this.fields().filter((field) => !this.rows().some(({ pointer }) => pointer === field.pointer)),
  );

  protected connect(path: string[], pointer: string): void {
    this.store.setText(path, pointer);
  }

  protected add(pointer: string): void {
    this.store.connectSeedField(this.list(), pointer);
  }

  protected addByName(field: HTMLInputElement): void {
    const name = field.value.trim();
    if (name !== '') {
      this.add(name.startsWith('/') ? name : toPointer(name.split('.')));
      field.value = '';
    }
  }

  protected rename(path: string[], field: HTMLInputElement): void {
    const old = path[path.length - 1];
    const name = field.value.trim();
    const taken = this.store.valueAt([...path.slice(0, -1), name]) !== undefined;
    if (name === '' || taken) {
      field.value = old;
    } else {
      this.store.rename(path, name);
    }
  }

  protected remove(path: string[]): void {
    this.store.remove(path, this.list() === 'spaces');
  }

  protected readonly fieldName = fieldName;
  protected readonly shortText = shortText;
}
