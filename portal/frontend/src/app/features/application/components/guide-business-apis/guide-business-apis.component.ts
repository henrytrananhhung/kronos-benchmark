import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { GuideExamples, partOf } from '../../services/guide-examples.service';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';

/** Section "Business APIs" of the Integration Guide. Java builds the requests from the published examples. */
@Component({
  selector: 'kronos-guide-business-apis',
  imports: [CopyBlockComponent, MessageComponent, RequestPreviewComponent],
  templateUrl: './guide-business-apis.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideBusinessApisComponent {
  private readonly examples = inject(GuideExamples);
  protected readonly standard = toSignal(this.examples.find('standard-seed'));
  private readonly custom = toSignal(this.examples.find('custom-api'));

  protected readonly reservePart = computed(() => partOf(this.standard(), 'operations', 'reserve'));
  protected readonly customPart = computed(() => partOf(this.custom(), 'operations', 'reserve'));
  protected readonly denied = JSON.stringify({ result: 'DENIED', why: 'OCCUPIED' }, null, 2);

  protected readonly values = [
    { name: '{{user.userId}}', meaning: 'ID of the user who sends the request', where: 'All' },
    {
      name: '{{user.data.vehicleId}}',
      meaning: 'Any field that Seed returned under “data” of the user',
      where: 'All',
    },
    { name: '{{space.spaceId}}', meaning: 'Your ID of the space', where: 'Reserve a space' },
    { name: '{{space.number}}', meaning: 'Number of the space, 1 to 80', where: 'Reserve a space' },
    {
      name: '{{space.data.zone}}',
      meaning: 'Any field that Seed returned under “data” of the space',
      where: 'Reserve a space',
    },
    { name: '{{booking.date}}', meaning: 'The booking date from Seed', where: 'All' },
    { name: '{{deposit.amount}}', meaning: 'The amount as a number: 25', where: 'Deposit money' },
    { name: '{{deposit.amountMinor}}', meaning: 'In whole cents: 2500', where: 'Deposit money' },
    { name: '{{deposit.amountText}}', meaning: 'As text: "25.00"', where: 'Deposit money' },
    { name: '{{operation.uuid}}', meaning: 'A new ID for every request', where: 'All' },
    { name: '{{money.currency}}', meaning: 'Such as USD', where: 'All' },
    { name: '{{batch.id}}', meaning: 'Name of the test data', where: 'All' },
    { name: '{{batch.runId}}', meaning: 'Name of the benchmark run', where: 'All' },
  ];
}
