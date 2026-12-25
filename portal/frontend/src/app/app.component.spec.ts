import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AppComponent } from './app.component';
import { routes } from './app.routes';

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
});
