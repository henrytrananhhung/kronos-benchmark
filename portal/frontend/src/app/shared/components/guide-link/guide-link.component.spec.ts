import { TestBed } from '@angular/core/testing';
import { GUIDE_SECTIONS } from '~/shared/utils/guide-sections';
import { GuideLinkComponent } from './guide-link.component';

describe('GuideLinkComponent', () => {
  function show(section: string, compact: boolean): HTMLAnchorElement {
    const fixture = TestBed.createComponent(GuideLinkComponent);
    fixture.componentRef.setInput('section', section);
    fixture.componentRef.setInput('compact', compact);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).querySelector('a')!;
  }

  it.each(GUIDE_SECTIONS.map(({ id, title }) => [id, title]))(
    'leads to the section %s in a new tab, so the page behind it keeps its state',
    (id, title) => {
      const link = show(id, false);

      expect(link.getAttribute('href')).toBe(`/my-app/guide/${id}`);
      expect(link.target).toBe('_blank');
      expect(link.textContent.trim()).toBe(`Integration Guide: ${title} (opens in a new tab)`);
    },
  );

  it('shows only a question mark in the compact form, with a name for a screen reader', () => {
    const link = show('monitoring', true);

    expect(link.textContent.trim()).toBe('?');
    expect(link.querySelector('span')!.getAttribute('aria-hidden')).toBe('true');
    expect(link.getAttribute('aria-label')).toBe(
      'Integration Guide: Infrastructure monitoring (opens in a new tab)',
    );
    expect(link.getAttribute('href')).toBe('/my-app/guide/monitoring');
    expect(link.target).toBe('_blank');
  });
});
