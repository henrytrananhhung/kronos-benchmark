import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Statement } from '~/shared/utils/statements';
import { StatementsComponent } from './statements.component';

const SETUP: Statement = {
  title: 'Setup',
  status: 'OK',
  label: 'Complete',
  means: 'Kronos has everything.',
  doesNotMean: 'That it is true.',
  at: null,
  action: { label: 'Open “Review”', route: ['/my-app/setup', 'review'], query: { app: 'a' } },
};

describe('StatementsComponent', () => {
  let fixture: ComponentFixture<StatementsComponent>;

  it('shows each statement apart, with its meaning, its time and a link', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(StatementsComponent);
    fixture.componentRef.setInput('statements', [
      SETUP,
      {
        ...SETUP,
        title: 'Integration trial',
        status: 'OUTDATED',
        label: 'Passed, before the last change',
        at: '2026-12-16T10:00:00Z',
        action: null,
      },
    ]);
    fixture.detectChanges();
    const items = [...(fixture.nativeElement as HTMLElement).querySelectorAll('li')];

    expect(items).toHaveLength(2);
    expect(items[0].textContent).toContain('Does not mean: That it is true.');
    expect(items[0].querySelector('a')?.getAttribute('href')).toBe('/my-app/setup/review?app=a');
    expect(items[1].textContent).toContain('Passed, before the last change');
    expect(items[1].textContent).toContain('2026');
    expect(items[1].querySelector('a')).toBeNull();
  });

  it('explains the compact ones on request', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(StatementsComponent);
    fixture.componentRef.setInput('statements', [SETUP]);
    fixture.componentRef.setInput('compact', true);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const button = element.querySelector('button')!;

    expect(element.textContent).toContain('Complete');
    expect(element.textContent).not.toContain('Does not mean');

    button.click();
    fixture.detectChanges();
    expect(element.textContent).toContain('Does not mean: That it is true.');
    expect(button.getAttribute('aria-expanded')).toBe('true');
  });
});
