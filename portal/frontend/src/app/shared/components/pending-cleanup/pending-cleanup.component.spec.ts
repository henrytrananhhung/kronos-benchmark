import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PendingCleanup } from '../../models/run.model';
import { Confirmation } from '../confirmation-dialog/confirmation-dialog.component';
import { ConfirmationService } from '../confirmation-dialog/confirmation.service';
import { PendingCleanupComponent } from './pending-cleanup.component';

const KEPT: PendingCleanup = {
  runId: 'r1',
  applicationId: 'team-x',
  baseUrl: 'http://x',
  batchIds: ['b1'],
  state: 'KEPT',
  problem: null,
  problemAt: null,
};

describe('PendingCleanupComponent', () => {
  let asked: Confirmation[];
  let answer: boolean;

  beforeEach(() => {
    asked = [];
    answer = true;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ConfirmationService,
          useValue: {
            ask: (confirmation: Confirmation) => {
              asked.push(confirmation);
              return of(answer);
            },
          },
        },
      ],
    });
  });

  function show(pending: PendingCleanup, compact = false) {
    const fixture = TestBed.createComponent(PendingCleanupComponent);
    fixture.componentRef.setInput('pending', pending);
    fixture.componentRef.setInput('compact', compact);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    return { fixture, element, button: element.querySelector<HTMLButtonElement>('button') };
  }

  it('asks the worker to clean up only after a confirmation that names everything', () => {
    const { fixture, button } = show(KEPT);
    const http = TestBed.inject(HttpTestingController);
    const emitted: unknown[] = [];
    fixture.componentInstance.requested.subscribe((progress) => emitted.push(progress));

    button!.click();

    expect(asked[0].facts).toEqual([
      { label: 'Application ID', value: 'team-x', strong: true },
      { label: 'Base URL', value: 'http://x' },
      { label: 'Run ID', value: 'r1' },
      { label: 'Batch ID', value: 'b1' },
    ]);
    http.expectOne({ method: 'POST', url: '/api/runs/r1/cleanup' }).flush({ run: {} });
    expect(emitted).toHaveLength(1);
  });

  it('removes nothing when the user keeps the data', () => {
    answer = false;
    show(KEPT).button!.click();

    TestBed.inject(HttpTestingController).expectNone('/api/runs/r1/cleanup');
  });

  it('shows a failed cleanup with its reason, manual guidance and a retry, without database commands', () => {
    const { element, button } = show({
      ...KEPT,
      state: 'FAILED',
      problem: 'The cleanup answered 500',
      problemAt: '2026-12-16T10:00:00Z',
    });
    const text = element.textContent;

    expect(text).toContain('The cleanup failed');
    expect(text).toContain('The cleanup answered 500');
    expect(text).toContain('inspect your own application, its database and its cache');
    expect(text).toContain('team-x');
    expect(text).toContain('http://x');
    expect(text).toContain('b1');
    expect(text).not.toMatch(/DELETE FROM|DROP |FLUSHALL/i);
    expect(button!.textContent).toContain('Try the cleanup again');
  });

  it('offers no second request while the worker is already cleaning up', () => {
    expect(show({ ...KEPT, state: 'CLEANING' }).button).toBeNull();
    expect(show({ ...KEPT, state: 'CLEANING' }, true).button).toBeNull();
  });
});
