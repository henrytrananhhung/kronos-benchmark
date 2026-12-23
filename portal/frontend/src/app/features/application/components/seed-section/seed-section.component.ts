import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatRadioModule } from '@angular/material/radio';
import { RouterLink } from '@angular/router';
import { ConfirmationService } from '~/shared/components/confirmation-dialog/confirmation.service';
import { MessageComponent } from '~/shared/components/message/message.component';
import { ConfigurationStore } from '~/features/application/services/configuration.store';
import { SetupFlow } from '~/features/application/services/setup-flow.service';
import { fieldName } from '~/features/application/utils/answer-fields';
import { isObject, JsonValue } from '~/features/application/utils/json-document';
import { describeValue, readRequest, valuesIn } from '~/features/application/utils/pasted-request';
import { sectionState, StepState } from '~/features/application/utils/setup';
import { understood } from '~/features/application/utils/understood';
import { count } from '~/shared/utils/numbers';
import { EndpointInstructionsComponent } from '../endpoint-instructions/endpoint-instructions.component';
import { FieldMappingComponent } from '../field-mapping/field-mapping.component';
import { LoginNeedComponent } from '../login-need/login-need.component';
import { MoneyQuestionComponent } from '../money-question/money-question.component';
import { PasteRequestComponent } from '../paste-request/paste-request.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { SeedAnswerComponent } from '../seed-answer/seed-answer.component';
import { SeedMappingComponent } from '../seed-mapping/seed-mapping.component';
import { SetupPanelComponent } from '../setup-panel/setup-panel.component';
import { StepIntroComponent } from '../step-intro/step-intro.component';
import { SeedStoryComponent } from '../seed-story/seed-story.component';
import { StepBarComponent } from '../step-bar/step-bar.component';
import { SavedValue, SavedValuesComponent } from '../saved-values/saved-values.component';

type Format = 'standard' | 'own';
type Section = 'format' | 'amounts' | 'login' | 'request' | 'response' | 'standard';

const REQUEST = ['seed', 'request'];
const RESPONSE = ['seed', 'response'];

/**
 * Step 2: what the Seed API receives and returns. A custom format is shown by pasting, then mapped field by field. The
 * step is one page with sections, and one section is open at a time.
 */
@Component({
  selector: 'kronos-seed-section',
  imports: [
    EndpointInstructionsComponent,
    FieldMappingComponent,
    LoginNeedComponent,
    MatButtonModule,
    MatRadioModule,
    MessageComponent,
    MoneyQuestionComponent,
    NgTemplateOutlet,
    PasteRequestComponent,
    RequestPreviewComponent,
    RouterLink,
    SavedValuesComponent,
    SeedAnswerComponent,
    SeedMappingComponent,
    SeedStoryComponent,
    SetupPanelComponent,
    StepBarComponent,
    StepIntroComponent,
  ],
  templateUrl: './seed-section.component.html',
  styleUrls: ['../../styles/choices.scss', './seed-section.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-3' },
})
export class SeedSectionComponent {
  protected readonly store = inject(ConfigurationStore);
  protected readonly flow = inject(SetupFlow);
  private readonly confirmation = inject(ConfirmationService);

  /** Part of the step from the address of the page. */
  readonly part = input<string>();

  protected readonly BODY = [...REQUEST, 'body'];
  private readonly pasting = viewChild(PasteRequestComponent);
  private readonly pasteAgain = signal(false);

  protected readonly ownRequest = computed(() => this.store.valueAt(REQUEST) !== undefined);
  protected readonly own = computed(() => this.ownRequest() || this.store.customAnswer());
  /** Nothing is chosen for a new application, because only the team knows its format. */
  protected readonly format = linkedSignal<Format | null>(() =>
    this.own() ? 'own' : this.store.textAt(['money', 'unit']) === '' ? null : 'standard',
  );
  private readonly points = computed(() => this.store.openPoints());
  private readonly openIn = (place: string) => sectionState(this.points(), [place]);

  /** The pasted request that is not used yet: its fields, and how many are not mapped. */
  private readonly draft = computed(() => {
    const { text, decisions } = this.store.pastedSeedRequest();
    const body = readRequest(text).body;
    const fields = body ? valuesIn(body) : [];
    return {
      fields: fields.length,
      open: fields.filter(({ pointer }) => !(pointer in decisions)).length,
    };
  });

  protected readonly formatState = computed<StepState>(() =>
    this.format() === null
      ? { kind: 'open', label: '1 to do' }
      : { kind: 'done', label: 'Complete' },
  );
  protected readonly amountsState = computed<StepState>(() => {
    const state = this.openIn('/money');
    return state.kind === 'done' && this.store.textAt(['money', 'unit']) === ''
      ? { kind: 'open', label: '1 to do' }
      : state;
  });
  protected readonly requestState = computed<StepState>(() => {
    if (this.hasPasted() && this.showPasting()) {
      const { open } = this.draft();
      return { kind: 'open', label: open > 0 ? `${open} to map` : 'Not used yet' };
    }
    // Before the first findings arrive, a missing body still counts.
    return this.ownRequest() && this.store.valueAt(this.BODY) === undefined
      ? { kind: 'open', label: '1 to do' }
      : this.openIn('/seed/request');
  });
  protected readonly responseState = computed(() => this.openIn('/seed/response'));

  protected readonly formatSummary = computed(() => {
    switch (this.format()) {
      case 'standard':
        return 'Kronos standard format';
      case 'own':
        return 'Custom format: you map the fields of your request and response';
      default:
        return 'Standard or custom';
    }
  });
  protected readonly amountsSummary = computed(() => {
    const currency = this.store.textAt(['money', 'currency']) || 'USD';
    switch (this.store.textAt(['money', 'unit'])) {
      case 'MAJOR':
        return `10 or 10.00 means ${currency} 10`;
      case 'MINOR':
        return `Amounts in the smallest unit, such as cents`;
      default:
        return 'How your Seed API writes an amount';
    }
  });
  protected readonly requestSummary = computed(() => {
    if (!this.ownRequest()) {
      return 'Kronos sends its standard request body';
    }
    if (this.hasPasted() && this.showPasting()) {
      const { fields, open } = this.draft();
      return `Pasted, ${fields - open} of ${fields} fields mapped. Not used yet`;
    }
    const fields = this.savedFields().length;
    return fields > 0 ? `${count(fields, 'field', 'fields')} mapped` : 'Paste a request body';
  });
  protected readonly responseSummary = computed(() => {
    const state = this.responseState();
    if (!this.store.customAnswer()) {
      return 'Your Seed API returns the standard response body';
    }
    return state.kind === 'done'
      ? 'All required values are mapped'
      : 'Paste one response body and map its fields';
  });

  /** One section is open at a time: the one in the address, or the first with something left to do. */
  protected readonly expanded = linkedSignal<
    { session: number; part: string | undefined },
    Section | null
  >({
    source: () => ({ session: this.store.session(), part: this.part() }),
    computation: ({ part }) =>
      untracked(() => {
        if (part === 'login') {
          return 'login';
        }
        if (part === 'request' && this.own()) {
          return 'request';
        }
        if (part === 'answer' && this.own()) {
          return 'response';
        }
        if (this.formatState().kind !== 'done') {
          return 'format';
        }
        if (this.amountsState().kind !== 'done') {
          return 'amounts';
        }
        if (this.own()) {
          return this.requestState().kind !== 'done'
            ? 'request'
            : this.responseState().kind !== 'done'
              ? 'response'
              : null;
        }
        return null;
      }),
  });

  /** The saved request in words, field by field. */
  protected readonly savedFields = computed<SavedValue[]>(() => {
    const body = this.store.valueAt(this.BODY);
    return isObject(body)
      ? valuesIn(body).map(({ pointer, value }) => ({
          key: pointer,
          name: fieldName(pointer),
          ...describeValue(pointer, value, this.store.variables('seed')),
        }))
      : [];
  });
  protected readonly editingFields = signal(false);
  protected readonly previewOpen = signal(false);

  protected readonly showPasting = computed(
    () =>
      this.pasteAgain() ||
      this.store.pastedSeedRequest().text.trim() !== '' ||
      this.store.valueAt(this.BODY) === undefined,
  );
  protected readonly hasPasted = computed(() => this.store.pastedSeedRequest().text.trim() !== '');
  protected readonly pasteReady = computed(() => this.pasting()?.ready() ?? false);
  protected readonly pasteNote = computed(() => this.pasting()?.note() ?? '');
  protected readonly answersOpen = computed(() => {
    const open = this.points().filter(
      (point) => point.link.part === 'answer' && point.kind !== 'hint',
    ).length;
    return open === 0
      ? ''
      : `${count(open, 'value of the response is', 'values of the response are')} not mapped yet. You can finish later.`;
  });

  /** A finished setup needs no new answer. Decided once for each application, so that typing never closes it. */
  protected readonly pasteOpen = linkedSignal({
    source: this.store.session,
    computation: () =>
      untracked(
        () => !this.store.illustrative() || !this.store.customAnswer() || this.answersOpen() !== '',
      ),
  });

  /** Without an answer, there is nothing to choose from. So the questions come after pasting. */
  protected readonly typing = signal(false);
  protected readonly showMapping = computed(
    () => this.typing() || !this.store.illustrative() || hasContent(this.store.valueAt(RESPONSE)),
  );

  protected readonly sampleProblem = computed(() =>
    this.store.illustrative() ? null : (this.store.preview()?.normalized?.problem ?? null),
  );
  /** What Java made of the pasted answer. Never shown for invented values. */
  protected readonly understood = computed(() => {
    const decimals = this.store.valueAt(['money', 'decimals']);
    return this.store.illustrative()
      ? []
      : understood(
          this.store.preview()?.normalized ?? null,
          this.store.textAt(['money', 'currency']),
          typeof decimals === 'number' ? decimals : 2,
        );
  });

  protected toggle(section: Section): void {
    this.expanded.update((open) => (open === section ? null : section));
  }

  protected changeFormat(format: Format): void {
    if (format === 'own') {
      this.store.set(['seed'], { request: {}, response: {} });
      return;
    }
    if (!this.own()) {
      this.format.set('standard');
      return;
    }
    this.askBefore([REQUEST, RESPONSE], 'Use the standard format?', () => {
      this.store.remove(['seed']);
      this.format.set('standard');
    });
  }

  protected useStandardRequest(): void {
    this.askBefore([REQUEST], 'Use the standard request?', () => {
      this.pasteAgain.set(false);
      this.store.setPastedSeedRequest({ text: '', decisions: {} });
      this.store.remove(REQUEST);
    });
  }

  protected useStandardAnswer(): void {
    this.askBefore([RESPONSE], 'Use the standard answer?', () => this.store.remove(RESPONSE));
  }

  protected describeRequest(): void {
    this.store.set(REQUEST, {});
  }

  protected describeAnswer(): void {
    this.store.set(RESPONSE, {});
  }

  protected replaceRequest(): void {
    this.pasteAgain.set(true);
  }

  protected keepRequest(): void {
    this.pasteAgain.set(false);
    this.store.setPastedSeedRequest({ text: '', decisions: {} });
  }

  /** Writes the pasted request into the setup, saves it and goes on with the response. */
  protected useRequest(): void {
    this.pasting()?.use(() => {
      this.pasteAgain.set(false);
      this.flow.save().subscribe((saved) => saved && this.expanded.set('response'));
    });
  }

  protected readonly stepNote = computed(() =>
    this.own() && this.hasPasted() && this.showPasting()
      ? 'The pasted request is not used yet. It is kept as a draft in this browser.'
      : this.answersOpen(),
  );

  private askBefore(paths: string[][], title: string, action: () => void): void {
    const described = paths.some((path) => hasContent(this.store.valueAt(path)));
    if (!described) {
      action();
      return;
    }
    const before = this.format();
    this.confirmation
      .ask({
        title,
        text: 'What you described for your own format is removed from this setup.',
        action: 'Use the standard',
        keep: 'Keep my format',
      })
      .subscribe((confirmed) => {
        if (confirmed) {
          action();
        } else {
          // Puts the old choice back on the screen.
          this.format.set(null);
          queueMicrotask(() => this.format.set(before));
        }
      });
  }
}

function hasContent(value: JsonValue | undefined): boolean {
  return isObject(value) && Object.keys(value).length > 0;
}
