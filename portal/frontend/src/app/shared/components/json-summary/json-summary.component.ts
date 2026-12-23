import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  input,
  output,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/**
 * A JSON text that somebody has pasted, shown small in place of its editor. The title goes inside. The caller hides
 * secrets before it hands over the text.
 */
@Component({
  selector: 'kronos-json-summary',
  imports: [MatButtonModule],
  templateUrl: './json-summary.component.html',
  styleUrl: './json-summary.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class JsonSummaryComponent {
  readonly text = input.required<string>();
  /** What the text is, for screen readers. */
  readonly label = input.required<string>();
  /** A line above the text, such as the method and the address of a request. */
  readonly line = input<string | null>(null);
  readonly action = input('Edit JSON');
  /** Somebody wants the editor back. */
  readonly edit = output();

  private readonly view = viewChild.required<ElementRef<HTMLElement>>('view');

  /** After editing, so that the keyboard goes on where the editor was. */
  focus(): void {
    this.view().nativeElement.focus();
  }
}
