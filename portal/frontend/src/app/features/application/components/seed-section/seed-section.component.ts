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
import { MatCardModule } from '@angular/material/card';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatRadioModule } from '@angular/material/radio';
import { RouterLink } from '@angular/router';
import { ConfirmationService } from '../../../../shared/components/confirmation-dialog/confirmation.service';
import { MessageComponent } from '../../../../shared/components/message/message.component';
import { ConfigurationStore } from '../../services/configuration.store';
import { SetupFlow } from '../../services/setup-flow.service';
import { isObject, JsonValue } from '../../utils/json-document';
import { understood } from '../../utils/understood';
import { EndpointInstructionsComponent } from '../endpoint-instructions/endpoint-instructions.component';
import { FieldMappingComponent } from '../field-mapping/field-mapping.component';
import { MoneyQuestionComponent } from '../money-question/money-question.component';
import { PasteRequestComponent } from '../paste-request/paste-request.component';
import { RequestPreviewComponent } from '../request-preview/request-preview.component';
import { SeedAnswerComponent } from '../seed-answer/seed-answer.component';
import { SeedMappingComponent } from '../seed-mapping/seed-mapping.component';
import { StepBarComponent } from '../step-bar/step-bar.component';

type Format = 'standard' | 'own';
type Part = 'format' | 'request' | 'answer';

const REQUEST = ['seed', 'request'];
const RESPONSE = ['seed', 'response'];

/** Step 2: what the Seed API receives and answers. An own format is shown by pasting, then explained value by value. */
@Component({
  selector: 'kronos-seed-section',
  imports: [
    EndpointInstructionsComponent,
    FieldMappingComponent,
    MatButtonModule,
    MatCardModule,
    MatExpansionModule,
    MatRadioModule,
    MessageComponent,
    MoneyQuestionComponent,
    NgTemplateOutlet,
    PasteRequestComponent,
    RequestPreviewComponent,
    RouterLink,
    SeedAnswerComponent,
    SeedMappingComponent,
    StepBarComponent,
  ],
  templateUrl: './seed-section.component.html',
  styleUrl: './seed-section.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex flex-col gap-4' },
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
  protected readonly shown = computed<Part>(() =>
    this.own() && (this.part() === 'request' || this.part() === 'answer')
      ? (this.part() as Part)
      : 'format',
  );
  protected readonly parts = computed(() => {
    const open = (part: string) =>
      this.store.openPoints().filter((point) => point.link.part === part && point.kind !== 'hint')
        .length;
    return [
      { id: 'format', label: '1. Format', open: 0 },
      { id: 'request', label: '2. Request', open: open('request') },
      { id: 'answer', label: '3. Answer', open: open('answer') },
    ];
  });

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
    const open = this.parts()[2].open;
    return open === 0
      ? ''
      : `${open} ${open === 1 ? 'value is' : 'values are'} open. You can finish later.`;
  });

  /** A finished setup needs no new answer. Decided once for each application, so that typing never closes it. */
  protected readonly pasteOpen = linkedSignal({
    source: () => this.store.summary()?.id,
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

  protected continueFromFormat(): void {
    if (this.own()) {
      this.flow.saveAndGo('test-data', { part: 'request' });
    } else {
      this.flow.saveAndGo('apis');
    }
  }

  protected continueFromRequest(): void {
    const next = () => this.flow.saveAndGo('test-data', { part: 'answer' });
    if (this.hasPasted()) {
      this.pasting()?.use(() => {
        this.pasteAgain.set(false);
        next();
      });
    } else {
      next();
    }
  }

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
