import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfigurationStore } from './configuration.store';

const SUMMARY = {
  id: 'team-x',
  name: 'Team X',
  baseUrl: 'http://x',
  updatedAt: '2026-12-16T10:00:00Z',
  valid: true,
  keySaved: false,
};

describe('ConfigurationStore', () => {
  let store: ConfigurationStore;
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    store = TestBed.inject(ConfigurationStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => vi.useRealTimers());

  function settle(): void {
    TestBed.tick();
    vi.advanceTimersByTime(300);
  }

  it('changes one field and keeps fields that it does not know', () => {
    store.start('{"application":{"id":"a","extra":1},"future":[1]}', []);

    store.set(['application', 'id'], 'b');

    expect(JSON.parse(store.text())).toEqual({
      application: { id: 'b', extra: 1 },
      future: [1],
    });
    expect(store.dirty()).toBe(true);
  });

  it('asks the backend once after several quick changes, and shows its findings', () => {
    store.start('{"application":{"id":"a"}}', [], '{"batchId":"b"}');
    settle();
    http
      .expectOne('/api/previews')
      .flush({ issues: [], management: {}, normalized: null, operations: {} });
    store.set(['application', 'id'], 'b');
    TestBed.tick();
    vi.advanceTimersByTime(100);
    store.set(['application', 'id'], 'c');
    expect(store.upToDate()).toBe(false);
    settle();

    const request = http.expectOne('/api/previews');
    expect(request.request.body).toEqual({
      configuration: store.text(),
      sampleSeedResponse: '{"batchId":"b"}',
    });
    request.flush({
      issues: [
        { severity: 'ERROR', location: '/application/id', message: 'Too short', hint: 'Use two' },
      ],
      management: {},
      normalized: null,
      operations: { reserve: { variables: [{ name: 'user.userId', sample: '"1"' }] } },
    });

    expect(store.upToDate()).toBe(true);
    expect(store.issueAt(['application', 'id'])).toBe('Too short. Use two');
    expect(store.errorCount()).toBe(1);
    expect(store.variables('reserve')).toHaveLength(1);
  });

  it('does not allow visual editing when it would change something unseen', () => {
    store.start('{"a":', []);
    expect(store.visualProblem()).toContain('not a JSON object');

    store.start('{"a":12345678901234567890}', []);
    expect(store.visualProblem()).toContain('round');

    store.start('{"a":1}', []);
    expect(store.visualProblem()).toBeNull();
  });

  it('saves under the ID of the configuration and keeps samples only in this tab', () => {
    store.start('{"application":{"id":"team-x"}}', []);
    store.setSample('seed', '{"token":"secret-sample"}');

    store.save().subscribe();
    const request = http.expectOne('/api/applications/team-x');
    expect(JSON.stringify(request.request.body)).not.toContain('secret-sample');
    request.flush({ summary: SUMMARY, configuration: store.text(), issues: [] });

    expect(store.dirty()).toBe(false);
    expect(store.summary()?.id).toBe('team-x');
    expect(sessionStorage.getItem('kronos.samples.team-x')).toContain('secret-sample');
  });

  it('offers the published sample answer when the format is the same', () => {
    const example = {
      id: 'e',
      name: 'E',
      configuration: '{"money":1}',
      seedResponse: '{"users":[]}',
    };

    store.start('{"application":{}}', [example]);
    expect(store.samples().seed).toBe('{"users":[]}');

    store.start('{"seed":{"response":{"booking":{}}}}', [example]);
    expect(store.samples().seed).toBe('');
  });
});
