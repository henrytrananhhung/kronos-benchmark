import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RequestPreview } from '~/features/application/models/preview.model';
import { hidesValue, maskedJson, maskedUrl } from '~/features/application/utils/suggestions';

/**
 * A request as the benchmark would send it. Built by the backend, and never sent from here. Values that look like secrets
 * or logins are hidden, as the backend hides the values of protected headers.
 */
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

  protected readonly headers = computed(() =>
    Object.entries(this.request()?.headers ?? {}).map(([name, value]) => [
      name,
      hidesValue('/' + name) && value !== '[REDACTED]' ? '•••' : value,
    ]),
  );
  protected readonly url = computed(() => maskedUrl(this.request()?.url ?? ''));
  protected readonly body = computed(() => {
    const body = this.request()?.body;
    return body ? maskedJson(body) : null;
  });
  /** Whether a value of the body is hidden, so the reader knows the dots are not what is sent. */
  protected readonly hidden = computed(() => {
    const request = this.request();
    const body = request?.body;
    return (
      (!!body && maskedJson(body) !== body) ||
      this.url() !== (request?.url ?? '') ||
      this.headers().some(([, value]) => value === '•••')
    );
  });
}
