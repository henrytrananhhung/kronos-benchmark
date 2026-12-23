import { TestBed } from '@angular/core/testing';
import { JsonSummaryComponent } from './json-summary.component';

describe('JsonSummaryComponent', () => {
  it('shows the text, takes the focus and gives the editor back', () => {
    const fixture = TestBed.createComponent(JsonSummaryComponent);
    fixture.componentRef.setInput('text', '{"a":1}');
    fixture.componentRef.setInput('label', 'Pasted request');
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const view = element.querySelector<HTMLElement>('[aria-label="Pasted request"]')!;
    expect(view.textContent).toBe('{"a":1}');

    fixture.componentRef.setInput('line', 'POST /reservations');
    fixture.detectChanges();
    expect(view.textContent).toBe('POST /reservations\n{"a":1}');

    document.body.append(element);
    fixture.componentInstance.focus();
    expect(document.activeElement).toBe(view);
    element.remove();

    let asked = 0;
    fixture.componentInstance.edit.subscribe(() => asked++);
    element.querySelector('button')!.click();
    expect(asked).toBe(1);
  });
});
