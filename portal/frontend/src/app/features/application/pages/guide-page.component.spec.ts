import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { GUIDE_SECTIONS } from '~/shared/utils/guide-sections';
import { routes } from '~/app.routes';
import { ConfigurationStore } from '../services/configuration.store';

@Component({ template: '' })
class OtherPageComponent {}

const IDS = GUIDE_SECTIONS.map(({ id }) => id);

describe('GuidePageComponent', () => {
  let harness: RouterTestingHarness;

  /** The real routes of the guide, and an empty page in place of every other page. */
  async function open(url: string): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            ...routes.filter(({ path }) => path?.startsWith('my-app/guide')),
            { path: '**', component: OtherPageComponent },
          ],
          withComponentInputBinding(),
        ),
      ],
    });
    harness = await RouterTestingHarness.create(url);
    return harness.fixture.nativeElement as HTMLElement;
  }

  const title = () => element().querySelector('#section-title')!.textContent;
  const element = () => harness.fixture.nativeElement as HTMLElement;

  async function press(link: Element): Promise<void> {
    (link as HTMLElement).click();
    await harness.fixture.whenStable();
    harness.detectChanges();
  }

  it('opens with the first section, also for an address that does not exist', async () => {
    await open('/my-app/guide');
    expect(TestBed.inject(Router).url).toBe('/my-app/guide/overview');
    expect(title()).toBe('What Kronos does');

    await harness.navigateByUrl('/my-app/guide/nothing-here');
    expect(title()).toBe('What Kronos does');
  });

  it.each(GUIDE_SECTIONS.map((section) => [section.id, section.title]))(
    'shows the section %s, and every link in it leads to an existing section',
    async (id, heading) => {
      const page = await open(`/my-app/guide/${id}`);

      expect(title()).toBe(heading);
      expect(page.querySelector('nav [aria-current="page"]')!.textContent).toBe(heading);
      expect(page.querySelector('.guide-text')!.textContent.trim().length).toBeGreaterThan(300);
      const targets = [...page.querySelectorAll('a[href^="/my-app/guide"]')].map(
        (link) => link.getAttribute('href')!.split(/[/#?]/)[3],
      );
      expect(targets.filter((target) => !(IDS as string[]).includes(target))).toEqual([]);
    },
  );

  it('starts with the walkthrough and the technical references among the first sections', async () => {
    const page = await open('/my-app/guide/overview');
    const first = [...page.querySelectorAll('nav ul:first-of-type a')].map((a) => a.textContent);

    expect(first).toEqual([
      'What Kronos does',
      'Complete walkthrough',
      'Before you begin',
      'What your application needs',
      'Technical references (OpenAPI)',
    ]);
  });

  it.each(['overview', 'references', 'troubleshooting'])(
    'offers the documentation as a download in the section %s',
    async (id) => {
      const page = await open(`/my-app/guide/${id}`);
      const link = page.querySelector<HTMLAnchorElement>('header a[download]')!;

      expect(link.textContent.trim()).toBe('Download documentation (ZIP)');
      expect(link.getAttribute('href')).toBe('/api/documentation');
      expect(link.download).toBe('kronos-documentation.zip');
    },
  );

  it('goes through all sections with Next, and back with Previous', async () => {
    const page = await open('/my-app/guide/overview');
    const seen = [title()];
    for (let next = page.querySelector('footer .next'); next;) {
      await press(next);
      seen.push(title());
      next = page.querySelector('footer .next');
    }
    expect(seen).toEqual(GUIDE_SECTIONS.map((section) => section.title));

    await press(page.querySelector('footer a')!);
    expect(title()).toBe(GUIDE_SECTIONS.at(-2)!.title);
  });

  it('moves the focus to the text when the section changes', async () => {
    const page = await open('/my-app/guide/overview');
    document.body.append(page);

    await press(page.querySelector('footer .next')!);

    expect(document.activeElement).toBe(page.querySelector('article'));
    page.remove();
  });

  it.each([
    ['/my-app/setup/test-data?app=team-x', 'the setup'],
    ['/run?application=team-x', 'Run Benchmark'],
    ['/reports/r1', 'Reports'],
    ['/somewhere', 'My App'],
  ])('leads back to %s, also after reading several sections', async (from, label) => {
    const page = await open(from);
    await harness.navigateByUrl('/my-app/guide/seed');
    await press(page.querySelector('footer .next')!);

    const back = page.querySelector('a.back')!;
    expect(back.textContent).toBe(`← Back to ${label}`);
    expect(back.getAttribute('href')).toBe(label === 'My App' ? '/my-app' : from);
  });

  it('keeps changes that are not saved, and says so', async () => {
    const page = await open('/my-app/setup/connection');
    const store = TestBed.inject(ConfigurationStore);
    store.start('{"application":{"name":"Not saved yet"}}');
    const before = store.text();

    await harness.navigateByUrl('/my-app/guide/seed');
    expect(page.textContent).toContain('Your unsaved changes are still there');
    const event = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);

    await press(page.querySelector('a.back')!);
    expect(TestBed.inject(Router).url).toBe('/my-app/setup/connection');
    expect(store.text()).toBe(before);
    expect(store.dirty()).toBe(true);
  });
});
