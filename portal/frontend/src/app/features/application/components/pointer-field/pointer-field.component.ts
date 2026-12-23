import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import {
  AnswerField,
  fieldName,
  pointerFrom,
  shortText,
} from '~/features/application/utils/answer-fields';

/** Chooses a field of an answer, from the fields of a sample or by typing its name. */
@Component({
  selector: 'kronos-pointer-field',
  imports: [MatAutocompleteModule, MatFormFieldModule, MatInputModule],
  templateUrl: './pointer-field.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class PointerFieldComponent {
  readonly pointer = input.required<string>();
  readonly fields = input<AnswerField[]>([]);
  readonly label = input.required<string>();
  /** A visible label, where no text beside the field explains it. */
  readonly caption = input('');
  readonly example = input('');
  readonly problem = input<string | null>(null);
  readonly pointerChange = output<string>();

  private readonly typed = signal('');
  protected readonly shown = computed(() => fieldName(this.pointer()));
  protected readonly options = computed(() => {
    const typed = this.typed().trim().toLowerCase();
    return this.fields()
      .map(({ pointer, value }) => ({ name: fieldName(pointer), sample: shortText(value) }))
      .filter((option) => option.name.toLowerCase().includes(typed));
  });

  protected search(text: string): void {
    this.typed.set(text);
  }

  protected commit(text: string): void {
    this.typed.set('');
    const pointer = pointerFrom(text);
    if (pointer !== this.pointer()) {
      this.pointerChange.emit(pointer);
    }
  }
}
