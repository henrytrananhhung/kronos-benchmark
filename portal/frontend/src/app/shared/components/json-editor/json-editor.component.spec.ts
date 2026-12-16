import { TestBed } from '@angular/core/testing';
import { EditorView } from '@codemirror/view';
import { JsonEditorComponent } from './json-editor.component';

describe('JsonEditorComponent', () => {
  function create(value: string) {
    const fixture = TestBed.createComponent(JsonEditorComponent);
    fixture.componentRef.setInput('value', value);
    fixture.componentRef.setInput('label', 'Configuration');
    TestBed.tick();
    const content = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('.cm-editor');
    return { fixture, view: EditorView.findFromDOM(content!)! };
  }

  it('shows the text and reports changes of the user', () => {
    const { fixture, view } = create('{"a":1}');
    expect(view.state.doc.toString()).toBe('{"a":1}');

    view.dispatch({ changes: { from: 5, to: 6, insert: '2' } });

    expect(fixture.componentInstance.value()).toBe('{"a":2}');
  });

  it('follows changes from outside', () => {
    const { fixture, view } = create('{}');

    fixture.componentRef.setInput('value', '{"b":true}');
    TestBed.tick();

    expect(view.state.doc.toString()).toBe('{"b":true}');
  });
});
