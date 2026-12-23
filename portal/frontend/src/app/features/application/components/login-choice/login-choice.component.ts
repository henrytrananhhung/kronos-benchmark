import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { AnswerField } from '~/features/application/utils/answer-fields';
import { suggestField, withoutSecrets } from '~/features/application/utils/suggestions';
import { PointerFieldComponent } from '../pointer-field/pointer-field.component';

/** How a test user logs in: a header, a text in front, and the field of the answer behind it. */
export interface LoginHeader {
  name: string;
  path: string;
  prefix: string;
}

type Kind = 'BEARER' | 'OWN' | 'OTHER';

/** Asks in the words of HTTP how the users of an application log in. Nothing is used before the button is pressed. */
@Component({
  selector: 'kronos-login-choice',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    PointerFieldComponent,
  ],
  templateUrl: './login-choice.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col items-start gap-2' },
})
export class LoginChoiceComponent {
  /** Fields of one user in the pasted answer. */
  readonly fields = input.required<AnswerField[]>();
  readonly chosen = output<LoginHeader>();

  protected readonly kind = signal<Kind | null>(null);
  protected readonly header = signal('');
  protected readonly prefix = signal('');
  protected readonly suggestion = computed(() => suggestField('login', this.fields()));
  protected readonly pointer = linkedSignal(() => this.suggestion()?.value ?? '');
  protected readonly shownFields = computed(() => withoutSecrets(this.fields()));

  /** Many applications return the word "Bearer" together with the token. */
  protected readonly complete = computed(() =>
    /^bearer\s/i.test(
      String(this.fields().find((field) => field.pointer === this.pointer())?.value ?? ''),
    ),
  );
  protected readonly login = computed<LoginHeader | null>(() => {
    const path = this.pointer();
    const header = this.header().trim();
    const prefix = this.prefix().trim();
    if (path === '') {
      return null;
    }
    switch (this.kind()) {
      case 'BEARER':
        return { name: 'Authorization', path, prefix: this.complete() ? '' : 'Bearer ' };
      case 'OWN':
        return header === '' ? null : { name: header, path, prefix: '' };
      case 'OTHER':
        // Without the space, the text and the login would be one word.
        return prefix === '' ? null : { name: 'Authorization', path, prefix: `${prefix} ` };
      default:
        return null;
    }
  });
}
