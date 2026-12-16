import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RequestPreview } from '../../models/preview.model';

/** A request as the benchmark would send it. Built by the backend, and never sent from here. */
@Component({
  selector: 'kronos-request-preview',
  templateUrl: './request-preview.component.html',
  styleUrl: './request-preview.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
})
export class RequestPreviewComponent {
  readonly title = input.required<string>();
  readonly request = input<RequestPreview>();
  /** Whether the request belongs to what is on the screen. */
  readonly upToDate = input(true);
  /** Whether the values are invented, because no answer of the Seed API was pasted. */
  readonly illustrative = input(false);

  protected readonly headers = computed(() => Object.entries(this.request()?.headers ?? {}));
}
