import { TestBed } from '@angular/core/testing';
import { StatusIndicatorComponent } from './status-indicator.component';

describe('StatusIndicatorComponent', () => {
  it.each([
    ['PASS', '✓', 'Pass'],
    ['FAIL', '✕', 'Fail'],
    ['INCOMPLETE', '?', 'Incomplete'],
    ['INVALID', '!', 'Needs review'],
    ['SOMETHING_NEW', '–', 'SOMETHING_NEW'],
  ])('shows %s as symbol and text', (status, symbol, label) => {
    const fixture = TestBed.createComponent(StatusIndicatorComponent);
    fixture.componentRef.setInput('status', status);
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent;
    expect(text).toContain(symbol);
    expect(text).toContain(label);
  });
});
