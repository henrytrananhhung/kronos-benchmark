import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AppComponent } from './app.component';
import { routes } from './app.routes';
import { StartPageComponent } from './features/application/pages/start-page.component';

describe('AppComponent', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  it('shows the three main pages in the navigation', () => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();

    const links = [...(fixture.nativeElement as HTMLElement).querySelectorAll('nav a')];
    expect(links.map((link) => link.textContent?.trim())).toEqual([
      'My App',
      'Run Benchmark',
      'Reports',
    ]);
  });

  it.each([
    [true, ['My App', 'Run Benchmark', 'Reports', 'Admin']],
    [false, ['My App', 'Run Benchmark', 'Reports']],
  ])('shows Admin only to administrators (admin: %s)', (admin, expected) => {
    const fixture = TestBed.createComponent(AppComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .match('/api/me')
      .forEach((request) => request.flush({ email: 'x@example.com', admin, mode: 'IAP' }));
    fixture.detectChanges();

    const links = [...(fixture.nativeElement as HTMLElement).querySelectorAll('nav a')];
    expect(links.map((link) => link.textContent?.trim())).toEqual(expected);
  });

  it.each([
    ['/my-app', 'My App'],
    ['/run', 'Run Benchmark'],
    ['/reports', 'Reports'],
    ['/admin', 'Access'],
    ['/admin/audit', 'Audit'],
    ['/admin/stop', 'Stop Kronos'],
  ])('opens %s', async (url, heading) => {
    const harness = await RouterTestingHarness.create(url);

    expect(harness.routeNativeElement?.querySelector('h1')?.textContent).toContain(heading);
  });

  it('offers the current version when the code of a page is gone, until another page opens', async () => {
    const router = TestBed.inject(Router);
    router.resetConfig([
      { path: 'my-app', component: StartPageComponent },
      { path: 'run', component: StartPageComponent },
      {
        path: 'reports/:runId',
        loadComponent: () =>
          Promise.reject(new TypeError('Failed to fetch dynamically imported module')),
      },
    ]);
    const fixture = TestBed.createComponent(AppComponent);
    const page = fixture.nativeElement as HTMLElement;
    const go = async (url: string) => {
      await router.navigateByUrl(url).catch(() => undefined);
      fixture.detectChanges();
    };
    await go('/my-app');
    expect(page.querySelector('[role="alert"]')).toBeNull();

    await go('/reports/r1?section=checks');
    const message = page.querySelector('[role="alert"]');
    expect(message?.textContent).toContain('The page could not be loaded');
    expect(message?.querySelector('a')?.getAttribute('href')).toBe('/reports/r1?section=checks');
    expect(message?.querySelector('a')?.textContent).toBe('Load the current version');
    expect(page.querySelector('main h1')?.textContent).toBe('My App');

    // First the tab of the page that is still open, where the click changes nothing but the message.
    for (const other of ['/my-app', '/run']) {
      await go('/reports/r1');
      expect(page.querySelector('[role="alert"]')).not.toBeNull();
      await go(other);
      expect(page.querySelector('[role="alert"]')).toBeNull();
    }
  });
});
