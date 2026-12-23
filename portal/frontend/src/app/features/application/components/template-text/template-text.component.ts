import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { PreviewVariable } from '~/features/application/models/preview.model';
import { placeholder, valueLabel, variablesIn } from '~/features/application/utils/kronos-values';

/** A text that may contain Kronos values. They are inserted from a menu, so nobody has to remember their names. */
@Component({
  selector: 'kronos-template-text',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule, MatMenuModule],
  templateUrl: './template-text.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class TemplateTextComponent {
  readonly value = input.required<string>();
  readonly label = input.required<string>();
  readonly variables = input.required<PreviewVariable[]>();
  readonly example = input('');
  readonly problem = input<string | null>(null);
  readonly valueChange = output<string>();

  private cursor: number | null = null;

  protected readonly options = computed(() =>
    this.variables().map(({ name, sample }) => ({ name, sample, label: valueLabel(name) })),
  );
  /** Explains the values in the text. */
  protected readonly used = computed(() =>
    [...new Set(variablesIn(this.value()))].map((name) => ({
      text: placeholder(name),
      label: valueLabel(name),
      sample: this.variables().find((variable) => variable.name === name)?.sample,
    })),
  );

  protected insert(field: HTMLInputElement, variable: string): void {
    const start = field.selectionStart ?? field.value.length;
    const end = field.selectionEnd ?? start;
    const before = field.value.slice(0, start) + placeholder(variable);
    field.value = before + field.value.slice(end);
    this.cursor = before.length;
    this.valueChange.emit(field.value);
  }

  /** After inserting, typing goes on behind the new value. Without it, the menu gives the focus back to its button. */
  protected goOn(field: HTMLInputElement): void {
    if (this.cursor !== null) {
      field.focus();
      field.setSelectionRange(this.cursor, this.cursor);
      this.cursor = null;
    }
  }
}
