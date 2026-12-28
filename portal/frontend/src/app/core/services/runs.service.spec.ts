import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Observable } from 'rxjs';
import { RunsService } from './runs.service';

describe('RunsService', () => {
  let backend: HttpTestingController;
  let runs: RunsService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    runs = TestBed.inject(RunsService);
    runs.findAll().subscribe();
    backend.expectOne('/api/runs').flush([{ runId: 'r1' }]);
    runs.worker().subscribe();
    backend.expectOne('/api/worker').flush({ available: true });
  });

  it('remembers the last list of runs, but not after a refused question', () => {
    expect(runs.latest()).toEqual([{ runId: 'r1' }]);

    runs.findAll().subscribe({ error: () => undefined });
    backend.expectOne('/api/runs').flush('', { status: 403, statusText: 'Forbidden' });

    expect(runs.latest()).toBeNull();
  });

  it.each<[string, () => Observable<unknown>, string]>([
    ['a report was deleted', () => runs.delete('r1'), '/api/runs/r1'],
    [
      'a report was shared or made private',
      () => runs.setVisibility('r1', 'PRIVATE'),
      '/api/runs/r1/visibility',
    ],
    ['a cleanup was requested', () => runs.cleanUp('r1'), '/api/runs/r1/cleanup'],
  ])('forgets what it knew when %s', (_, act, url) => {
    act().subscribe();
    expect(runs.latest()).not.toBeNull();
    expect(runs.latestWorker()).not.toBeNull();
    backend.expectOne(url).flush(null);

    expect(runs.latest()).toBeNull();
    expect(runs.latestWorker()).toBeNull();
  });
});
