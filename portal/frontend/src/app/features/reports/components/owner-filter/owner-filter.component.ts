import { ChangeDetectionStrategy, Component, computed, input, model, signal } from '@angular/core';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RunSummary } from '~/shared/models/run.model';
import { ownerOf, UNKNOWN_OWNER } from '~/features/reports/utils/run-filters';

function labelOf(owner: string): string {
  return owner === UNKNOWN_OWNER ? 'Owner not known' : owner || 'All owners';
}

/**
 * Chooses whose runs the list shows, by typing a part of the email address or from the list. Kronos knows people only
 * by this address. A text that fits nobody, or that was not chosen, filters nothing.
 */
@Component({
  selector: 'kronos-owner-filter',
  imports: [MatAutocompleteModule, MatFormFieldModule, MatInputModule],
  templateUrl: './owner-filter.component.html',
  styleUrl: './owner-filter.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class OwnerFilterComponent {
  /** All runs that the person may see. Nobody else is ever offered. */
  readonly runs = input.required<RunSummary[]>();
  /** An email address, UNKNOWN_OWNER, or empty for all owners. */
  readonly owner = model.required<string>();

  protected readonly labelOf = labelOf;
  protected readonly shown = computed(() => this.owner() && labelOf(this.owner()));
  private readonly typed = signal('');
  /** In the order of the addresses, "not known" last. A chosen owner stays, also without any run left. */
  private readonly owners = computed(() => {
    const chosen = this.owner();
    const found = new Set([...this.runs().map(ownerOf), ...(chosen ? [chosen] : [])]);
    const unknown = found.delete(UNKNOWN_OWNER);
    return [...[...found].sort((a, b) => a.localeCompare(b)), ...(unknown ? [UNKNOWN_OWNER] : [])];
  });
  protected readonly options = computed(() => {
    const typed = this.typed().trim().toLowerCase();
    return ['', ...this.owners()].filter((owner) => labelOf(owner).toLowerCase().includes(typed));
  });

  /** An emptied field means all owners. Any other text only searches, until one of them is chosen. */
  protected search(text: string): void {
    this.typed.set(text);
    if (!text.trim()) {
      this.owner.set('');
    }
  }

  /** The field always names the owner that counts, also after a text that nobody chose. */
  protected leave(field: HTMLInputElement): void {
    this.typed.set('');
    field.value = this.shown();
  }
}
