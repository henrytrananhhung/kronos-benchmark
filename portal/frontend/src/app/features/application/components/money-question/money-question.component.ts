import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { ConfigurationStore } from '../../services/configuration.store';

/** What an amount means. Never guessed, because a wrong answer changes every financial result. */
@Component({
  selector: 'kronos-money-question',
  imports: [MatCardModule, MatExpansionModule, MatFormFieldModule, MatInputModule, MatRadioModule],
  templateUrl: './money-question.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class MoneyQuestionComponent {
  protected readonly store = inject(ConfigurationStore);

  protected readonly UNIT = ['money', 'unit'];
  protected readonly CURRENCY = ['money', 'currency'];
  protected readonly DECIMALS = ['money', 'decimals'];

  protected readonly currency = computed(() => this.store.textAt(this.CURRENCY) || 'USD');
  protected readonly decimals = computed(() => this.store.valueAt(this.DECIMALS));
  protected readonly smallest = computed(() => {
    const decimals = this.decimals();
    return typeof decimals === 'number' ? 10 * 10 ** decimals : 1000;
  });
  protected readonly otherCurrency = computed(
    () =>
      this.currency() !== 'USD' ||
      this.decimals() !== 2 ||
      this.store.issueAt(this.CURRENCY) !== null ||
      this.store.issueAt(this.DECIMALS) !== null,
  );

  protected changeDecimals(field: HTMLInputElement): void {
    const decimals = Number(field.value);
    if (field.value !== '' && Number.isInteger(decimals)) {
      this.store.set(this.DECIMALS, decimals);
    } else {
      field.value = String(this.decimals() ?? '');
    }
  }
}
