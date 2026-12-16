import { Clipboard } from '@angular/cdk/clipboard';
import { TestBed } from '@angular/core/testing';
import { CopyBlockComponent } from './copy-block.component';

describe('CopyBlockComponent', () => {
  it.each([
    [true, 'Copied'],
    [false, 'Select the text to copy it'],
  ])('copies the whole text and says whether it worked (%s)', (worked, message) => {
    const copy = vi.fn(() => worked);
    TestBed.configureTestingModule({ providers: [{ provide: Clipboard, useValue: { copy } }] });
    const fixture = TestBed.createComponent(CopyBlockComponent);
    fixture.componentRef.setInput('title', 'Request');
    fixture.componentRef.setInput('text', '{\n  "a": 1\n}');
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    element.querySelector('button')!.click();
    fixture.detectChanges();

    expect(copy).toHaveBeenCalledWith('{\n  "a": 1\n}');
    expect(element.querySelector('[role="status"]')!.textContent).toBe(message);
  });
});
