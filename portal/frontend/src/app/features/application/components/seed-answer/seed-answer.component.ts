import {
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  linkedSignal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { ApplicationsService } from '../../../../core/services/applications.service';
import { JsonEditorComponent } from '../../../../shared/components/json-editor/json-editor.component';
import { ConfigurationStore } from '../../services/configuration.store';
import { fieldsIn, listsIn } from '../../utils/answer-fields';
import { maskedJson } from '../../utils/suggestions';

const EXAMPLE = `For example:
{
  "accounts": [ { "id": 1001, "token": "example", "balance": 100 } ],
  "slots": [ { "id": 12, "number": 12 } ],
  …
}`;

/** Takes a response of the Seed API and says what was found in it. After pasting, it is shown small and without secrets. */
@Component({
  selector: 'kronos-seed-answer',
  imports: [JsonEditorComponent, MatButtonModule],
  templateUrl: './seed-answer.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class SeedAnswerComponent {
  protected readonly store = inject(ConfigurationStore);
  private readonly applications = inject(ApplicationsService);

  protected readonly pasted = computed(() => this.store.samples().seed);
  protected readonly wrong = computed(
    () => !this.store.illustrative() && this.store.seedAnswer() === undefined,
  );
  protected readonly found = computed(() => {
    const answer = this.store.illustrative() ? undefined : this.store.seedAnswer();
    if (answer === undefined) {
      return null;
    }
    const lists = listsIn(answer).length;
    const fields = fieldsIn(answer).length;
    return `${lists} ${lists === 1 ? 'list' : 'lists'} and ${fields} ${fields === 1 ? 'field' : 'fields'} found`;
  });
  protected readonly masked = computed(() => maskedJson(this.pasted()));

  /** A response that is already there is shown small. Somebody who pastes one sees it small afterwards. */
  protected readonly editing = linkedSignal(() => this.store.illustrative());
  private readonly compactView = viewChild<ElementRef<HTMLElement>>('compact');

  protected readonly EXAMPLE = EXAMPLE;

  protected paste(text: string): void {
    const before = this.pasted();
    this.store.setSample('seed', text);
    if (before.trim() === '' && !this.wrong()) {
      this.doneEditing();
    }
  }

  protected doneEditing(): void {
    this.editing.set(false);
    setTimeout(() => this.compactView()?.nativeElement.focus());
  }

  /** The published example in the format that was chosen. */
  protected insertExample(): void {
    this.applications.examples().subscribe((examples) => {
      const id = this.store.customAnswer() ? 'custom-api' : 'standard-seed';
      const example = examples.find((candidate) => candidate.id === id);
      if (example) {
        this.store.setSample('seed', example.seedResponse);
        this.editing.set(false);
      }
    });
  }
}
