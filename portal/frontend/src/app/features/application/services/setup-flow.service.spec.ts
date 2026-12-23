import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { ConfirmationService } from '../../../shared/components/confirmation-dialog/confirmation.service';
import { ApplicationSummary } from '../../../shared/models/application.model';
import { summaryOf } from '../../../shared/testing/application-summary';
import { ConfigurationStore } from './configuration.store';
import { SetupFlow } from './setup-flow.service';

const CONFIGURATION = JSON.stringify({ application: { id: 'team-x', baseUrl: 'https://team-x' } });
const WAITING = summaryOf({
  target: { origin: 'https://team-x', status: 'WAITING', approvedBy: null, approvedAt: null },
});
const APPROVED: ApplicationSummary = {
  ...WAITING,
  target: {
    origin: 'https://team-x',
    status: 'APPROVED',
    approvedBy: 'admin@example.org',
    approvedAt: '2026-12-20T10:00:00Z',
  },
};

describe('SetupFlow and the approval of a target', () => {
  let flow: SetupFlow;
  let store: ConfigurationStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ConfirmationService, useValue: { ask: () => of(true) } },
      ],
    });
    flow = TestBed.inject(SetupFlow);
    store = TestBed.inject(ConfigurationStore);
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    store.open('team-x').subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: WAITING, configuration: CONFIGURATION });
    http.match('/api/previews').forEach((request) => request.flush({}));
  });

  it('shows an approval given in the list in the open application', () => {
    flow.approveTarget(WAITING);
    http.expectOne('/api/applications/team-x/target-approval').flush({ summary: APPROVED });
    http.expectOne('/api/applications').flush([APPROVED]);

    expect(store.summary()!.target.status).toBe('APPROVED');
  });

  it('shows a revocation in the open application', () => {
    store.updateSummary(APPROVED);
    flow.revokeTarget(APPROVED);
    http.expectOne('/api/applications/team-x/target-approval').flush({ summary: WAITING });
    http.expectOne('/api/applications').flush([WAITING]);

    expect(store.summary()!.target.status).toBe('WAITING');
  });

  it('takes the state of the list when the open application is opened again, and keeps unsaved text', () => {
    store.set(['application', 'name'], 'Changed');
    flow.open(APPROVED, 'trial');

    expect(store.summary()!.target.status).toBe('APPROVED');
    expect(store.textAt(['application', 'name'])).toBe('Changed');
  });

  it('never gives the open application the summary of another one', () => {
    store.updateSummary({ ...APPROVED, id: 'other' });

    expect(store.summary()!.id).toBe('team-x');
    expect(store.summary()!.target.status).toBe('WAITING');
  });

  it('sends somebody who may only run an application to Run Benchmark, without opening its setup', () => {
    const navigate = TestBed.inject(Router).navigate as unknown as ReturnType<typeof vi.fn>;
    flow.open(summaryOf({ id: 'shared', managed: false, role: 'RUNNER', sharing: null }), 'review');

    expect(navigate).toHaveBeenCalledWith(['/run'], { queryParams: { application: 'shared' } });
    http.expectNone('/api/applications/shared');
    expect(store.summary()!.id).toBe('team-x');
  });

  it('neither exports nor copies a setup that the backend withholds', () => {
    const shared = summaryOf({ id: 'shared', managed: false, role: 'RUNNER', sharing: null });
    flow.export(shared);
    http.expectOne('/api/applications/shared').flush({ summary: shared, configuration: null });
    expect(flow.error()!.message).toContain('Only the owner');
  });
});
