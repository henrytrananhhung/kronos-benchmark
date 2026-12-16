import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  ElementRef,
  inject,
  input,
  model,
  untracked,
  viewChild,
} from '@angular/core';
import { defaultKeymap, history, historyKeymap } from '@codemirror/commands';
import { json, jsonParseLinter } from '@codemirror/lang-json';
import {
  bracketMatching,
  defaultHighlightStyle,
  indentOnInput,
  syntaxHighlighting,
} from '@codemirror/language';
import { linter, lintGutter } from '@codemirror/lint';
import { EditorState } from '@codemirror/state';
import {
  EditorView,
  highlightActiveLine,
  keymap,
  lineNumbers,
  placeholder,
} from '@codemirror/view';

/** JSON text with line numbers, colours and marked syntax mistakes. */
@Component({
  selector: 'kronos-json-editor',
  templateUrl: './json-editor.component.html',
  styleUrl: './json-editor.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[style.--editor-height]': 'height()' },
})
export class JsonEditorComponent {
  readonly value = model.required<string>();
  readonly label = input.required<string>();
  readonly height = input('24rem');
  /** Shown in grey while the editor is empty. It is never part of the text. */
  readonly placeholder = input('');

  private readonly host = viewChild.required<ElementRef<HTMLElement>>('host');
  private view: EditorView | null = null;

  constructor() {
    afterNextRender(() => this.create());
    effect(() => this.show(this.value()));
    inject(DestroyRef).onDestroy(() => this.view?.destroy());
  }

  private create(): void {
    this.view = new EditorView({
      parent: this.host().nativeElement,
      state: EditorState.create({
        doc: untracked(this.value),
        extensions: [
          lineNumbers(),
          highlightActiveLine(),
          placeholder(untracked(this.placeholder)),
          history(),
          indentOnInput(),
          bracketMatching(),
          syntaxHighlighting(defaultHighlightStyle),
          json(),
          // An empty editor waits for a text. That is not a mistake.
          linter((view) => (view.state.doc.length === 0 ? [] : jsonParseLinter()(view))),
          lintGutter(),
          // Tab is left alone, so that people who use the keyboard can leave the editor.
          keymap.of([...defaultKeymap, ...historyKeymap]),
          EditorView.lineWrapping,
          EditorView.contentAttributes.of({ 'aria-label': untracked(this.label) }),
          EditorView.updateListener.of((update) => {
            if (update.docChanged) {
              this.value.set(update.state.doc.toString());
            }
          }),
        ],
      }),
    });
  }

  private show(text: string): void {
    const current = this.view?.state.doc.toString();
    if (this.view && current !== text) {
      this.view.dispatch({ changes: { from: 0, to: this.view.state.doc.length, insert: text } });
    }
  }
}
