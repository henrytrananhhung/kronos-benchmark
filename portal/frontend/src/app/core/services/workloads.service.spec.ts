import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SETTINGS } from '~/shared/testing/workload-settings';
import { WorkloadsService } from './workloads.service';

describe('WorkloadsService', () => {
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  const current = () =>
    TestBed.runInInjectionContext(() => TestBed.inject(WorkloadsService).current());

  it('asks for the fixed numbers once, and again only after a failure', () => {
    const failed = current();
    backend.expectOne('/api/workloads').flush('', { status: 503, statusText: 'Unavailable' });
    expect(failed()).toBeNull();

    const first = current();
    backend.expectOne('/api/workloads').flush(SETTINGS);

    expect(first()).toEqual(SETTINGS);
    expect(current()()).toEqual(SETTINGS);
    backend.verify();
  });
});
