import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { CopyBlockComponent } from '../../../../shared/components/copy-block/copy-block.component';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { GuideExamples, partOf } from '../../services/guide-examples.service';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';

/** Section "Standard or custom format" of the Integration Guide, with the published custom example. */
@Component({
  selector: 'kronos-guide-formats',
  imports: [CopyBlockComponent, MessageComponent, RequestPreviewComponent, RouterLink],
  templateUrl: './guide-formats.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class GuideFormatsComponent {
  protected readonly example = toSignal(inject(GuideExamples).find('custom-seed'));
  protected readonly seedPart = computed(() => partOf(this.example(), 'seed'));

  /** The fields of contract/examples/custom-seed.json and its Seed response. */
  protected readonly requestRows = [
    { field: 'batch', value: 'Test batch ID', sample: '"…-trial"' },
    { field: 'page.from', value: 'Users to skip', sample: '0' },
    { field: 'page.size', value: 'Users to create in this call', sample: '50' },
    { field: 'page.of', value: 'Users in total', sample: '50' },
    { field: 'wallet.openingCents', value: 'Opening balance in cents', sample: '10000' },
    { field: 'wallet.currency', value: 'Currency', sample: '"USD"' },
    { field: 'slots', value: 'Number of spaces', sample: '80' },
    { field: 'loginUntil', value: 'Logins valid until', sample: 'a time' },
  ];
  protected readonly responseRows = [
    { value: 'List of users', field: 'accounts', sample: 'one entry for each user' },
    { value: 'User ID', field: 'accounts[].id', sample: '1001' },
    { value: 'Vehicle ID', field: 'accounts[].car_id', sample: '2001' },
    { value: 'Opening balance', field: 'accounts[].balance', sample: '100' },
    {
      value: 'Login header “Authorization”',
      field: 'accounts[].accessToken',
      sample: '“Bearer ” + the token',
    },
    { value: 'Logins are valid until', field: 'loginValidUntil', sample: 'a time' },
    { value: 'List of spaces', field: 'slots', sample: 'one entry for each space' },
    { value: 'Space ID', field: 'slots[].ref', sample: '12' },
    { value: 'Space number, 1 to 80', field: 'slots[].label', sample: '12' },
    { value: 'Booking is open', field: 'window.isOpen', sample: 'true' },
    { value: 'Booking date', field: 'window.day', sample: '2026-12-17' },
    { value: 'Price of a reservation', field: 'window.fee', sample: '10.00' },
  ];
}
