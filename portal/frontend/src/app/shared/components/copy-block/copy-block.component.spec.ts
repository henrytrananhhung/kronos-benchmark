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

    expect(element.querySelector('pre')).not.toBeNull();
    expect(copy).toHaveBeenCalledWith('{\n  "a": 1\n}');
    expect(element.querySelector('[role="status"]')!.textContent).toBe(message);
  });

  it('copies a long text without showing it', () => {
    const copy = vi.fn(() => true);
    TestBed.configureTestingModule({ providers: [{ provide: Clipboard, useValue: { copy } }] });
    const fixture = TestBed.createComponent(CopyBlockComponent);
    fixture.componentRef.setInput('title', 'Complete response');
    fixture.componentRef.setInput('text', 'very long');
    fixture.componentRef.setInput('collapsed', true);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = (name: string) =>
      element.querySelector<HTMLButtonElement>(`[aria-label="${name}"]`)!;
    expect(element.querySelector('pre')).toBeNull();

    button('Copy: Complete response').click();
    expect(copy).toHaveBeenCalledWith('very long');

    button('Show: Complete response').click();
    fixture.detectChanges();
    expect(element.querySelector('pre')!.textContent).toBe('very long');
  });
});
