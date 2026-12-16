import { Clipboard } from '@angular/cdk/clipboard';
import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';

/** Text that people take into their own application, with a button that copies it. */
@Component({
  selector: 'kronos-copy-block',
  imports: [MatButtonModule],
  templateUrl: './copy-block.component.html',
  styleUrl: './copy-block.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block min-w-0' },
})
export class CopyBlockComponent {
  private readonly clipboard = inject(Clipboard);

  readonly title = input.required<string>();
  readonly text = input.required<string>();

  protected readonly result = signal<'Copied' | 'Select the text to copy it' | null>(null);

  protected copy(): void {
    this.result.set(this.clipboard.copy(this.text()) ? 'Copied' : 'Select the text to copy it');
    setTimeout(() => this.result.set(null), 3_000);
  }
}
