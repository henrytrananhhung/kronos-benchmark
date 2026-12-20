import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { summaryOf } from '../../../shared/testing/application-summary';
import { ConfigurationStore, forgetInTab } from './configuration.store';

const NOTHING_FOUND = { issues: [], management: {}, normalized: null, operations: {} };

describe('ConfigurationStore', () => {
  let store: ConfigurationStore;
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    sessionStorage.clear();
    localStorage.clear();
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

  function saveTeamX(): void {
    store.save().subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf({ keySaved: false }), configuration: store.text() });
  }

  it('changes one field and keeps fields that it does not know', () => {
    store.start('{"application":{"id":"a","extra":1},"future":[1]}');

    store.set(['application', 'id'], 'b');

    expect(JSON.parse(store.text())).toEqual({
      application: { id: 'b', extra: 1 },
      future: [1],
    });
    expect(store.dirty()).toBe(true);
  });

  it('starts a new application without any value that only its team knows', () => {
    store.startNew();

    expect(store.valueAt(['application'])).toEqual({});
    expect(store.valueAt(['operations'])).toEqual({});
    expect(store.valueAt(['money', 'unit'])).toBeUndefined();
    expect(store.valueAt(['seed'])).toBeUndefined();
    expect(store.text()).not.toContain('mock');
  });

  it('removes a value when its field is emptied, so that it counts as missing', () => {
    store.start('{"application":{"name":"A","baseUrl":"http://a"}}');

    store.setText(['application', 'baseUrl'], '');

    expect(store.valueAt(['application'])).toEqual({ name: 'A' });
  });

  it('asks the backend once after several quick changes, and shows its findings', () => {
    store.start('{"application":{"id":"a"}}');
    store.setSample('seed', '{"batchId":"b"}');
    settle();
    http.expectOne('/api/previews').flush(NOTHING_FOUND);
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
        {
          severity: 'ERROR',
          location: '/application/id',
          message: 'Too short',
          hint: 'Use two',
          missing: null,
        },
      ],
      management: {},
      normalized: null,
      operations: { reserve: { variables: [{ name: 'user.userId', sample: '"1"' }] } },
    });

    expect(store.upToDate()).toBe(true);
    expect(store.issueAt(['application', 'id'])).toBe('Too short. Use two');
    expect(store.openPoints()).toMatchObject([{ kind: 'wrong', step: 'connection' }]);
    expect(store.variables('reserve')).toHaveLength(1);
  });

  it('does not allow visual editing when it would change something unseen', () => {
    store.start('{"a":');
    expect(store.visualProblem()).toContain('not a JSON object');

    store.start('{"a":12345678901234567890}');
    expect(store.visualProblem()).toContain('round');

    store.start('{"a":1}');
    expect(store.visualProblem()).toBeNull();
  });

  it('saves under the ID of the configuration and keeps samples only in this tab', () => {
    store.start('{"application":{"id":"team-x"}}');
    store.setSample('seed', '{"token":"secret-sample"}');
    store.setPastedSeedRequest({ text: '{"apiToken":"secret-request"}', decisions: {} });

    store.save().subscribe();
    const request = http.expectOne('/api/applications/team-x');
    expect(JSON.stringify(request.request.body)).not.toContain('secret-');
    request.flush({ summary: summaryOf(), configuration: store.text() });

    expect(store.dirty()).toBe(false);
    expect(store.summary()?.id).toBe('team-x');
    expect(sessionStorage.getItem('kronos.tab.team-x')).toContain('secret-sample');
    expect(Object.keys(localStorage)).toEqual(['kronos.draft.team-x']);
    expect(localStorage.getItem('kronos.draft.team-x')).not.toContain('secret-');
  });

  it('creates a new application without replacing one, and changes only what it has read', () => {
    const savedWith = (revision: string) => {
      const request = http.expectOne('/api/applications/team-x');
      const { headers } = request.request;
      request.flush({ summary: summaryOf({ revision }), configuration: store.text() });
      return [headers.get('If-None-Match'), headers.get('If-Match')];
    };
    store.start('{"application":{"id":"team-x"}}');
    store.save().subscribe();
    expect(savedWith('rev-1')).toEqual(['*', null]);

    store.set(['application', 'name'], 'A');
    store.save().subscribe();
    expect(savedWith('rev-2')).toEqual([null, '"rev-1"']);

    // Reading only the summary again says nothing about the text on the screen, which is still the old one.
    store.refreshSummary().subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf({ revision: 'rev-of-somebody-else' }), configuration: '{}' });
    store.save().subscribe();
    expect(savedWith('rev-3')).toEqual([null, '"rev-2"']);

    store.start('{"application":{"id":"team-x"}}');
    store.save('rev-agreed').subscribe();
    expect(savedWith('rev-4')).toEqual([null, '"rev-agreed"']);
  });

  it('brings back a safe draft of the request after the tab was closed, without secrets', () => {
    const pasted = {
      text: '{"batch":"b","apiToken":"secret-request","count":5}',
      decisions: { '/batch': '{{batch.id}}', '/apiToken': 'secret-request' },
    };
    store.start('{"application":{"id":"team-x"}}');
    saveTeamX();
    store.setPastedSeedRequest(pasted);
    store.close();
    sessionStorage.clear();

    store.open('team-x').subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: '{"application":{"id":"team-x"}}' });

    const kept = store.pastedSeedRequest();
    expect(JSON.stringify(kept)).not.toContain('secret-');
    expect(kept.decisions).toEqual({ '/batch': '{{batch.id}}' });
    expect(JSON.parse(kept.text)).toEqual({ batch: 'b', apiToken: '••• not kept', count: 5 });
    expect(store.dirty()).toBe(false);
  });

  it('keeps the last safe draft while the pasted text is no JSON, and removes it with an empty text', () => {
    store.start('{"application":{"id":"team-x"}}');
    saveTeamX();
    store.setPastedSeedRequest({ text: '{"batch":"b"}', decisions: {} });
    store.setPastedSeedRequest({ text: '{"batch":"b", "token": "secret-half', decisions: {} });

    expect(localStorage.getItem('kronos.draft.team-x')).toContain('"batch');
    expect(localStorage.getItem('kronos.draft.team-x')).not.toContain('secret-');

    store.setPastedSeedRequest({ text: '', decisions: {} });
    expect(localStorage.getItem('kronos.draft.team-x')).toBeNull();
  });

  it('forgets the draft in the browser together with the data of the tab', () => {
    store.start('{"application":{"id":"team-x"}}');
    saveTeamX();
    store.setPastedSeedRequest({ text: '{"batch":"b"}', decisions: {} });

    forgetInTab('team-x');

    expect(localStorage.getItem('kronos.draft.team-x')).toBeNull();
    expect(sessionStorage.getItem('kronos.tab.team-x')).toBeNull();
  });

  it('brings back unfinished decisions when the application is opened again in this tab', () => {
    const pasted = { text: '{"batch":"b"}', decisions: { '/batch': '{{batch.id}}' } };
    store.start('{"application":{"id":"team-x"}}');
    saveTeamX();
    store.setPastedSeedRequest(pasted);
    store.close();
    expect(store.pastedSeedRequest().text).toBe('');

    store.open('team-x').subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: '{"application":{"id":"team-x"}}' });

    expect(store.pastedSeedRequest()).toEqual(pasted);
    expect(store.dirty()).toBe(false);
  });

  it('brings back safe drafts of business requests, but never examples of responses', () => {
    store.start('{"application":{"id":"team-x"}}');
    saveTeamX();
    store.setPastedRequest('reserve', {
      line: 'PUT /v2/lots/12/claim?access_key=secret-query',
      text: '{"car":"c-1","auth":{"value":"secret-auth"}}',
      decisions: {
        '/car': '{{user.data.vehicleId}}',
        '/auth/value': 'Bearer secret-mixed {{batch.id}}',
      },
    });
    store.setCaseSample('reserve:REJECTED:SPACE_TAKEN', '{"code":"TAKEN","token":"secret-case"}');

    const draft = localStorage.getItem('kronos.draft.team-x') ?? '';
    expect(draft).toContain('/v2/lots/12/claim');
    expect(draft).not.toContain('secret-');
    expect(draft).not.toContain('TAKEN');

    store.close();
    sessionStorage.clear();
    store.open('team-x').subscribe();
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: '{"application":{"id":"team-x"}}' });

    const kept = store.pastedRequest('reserve');
    expect(kept.decisions).toEqual({ '/car': '{{user.data.vehicleId}}' });
    expect(JSON.stringify(kept)).not.toContain('secret-');
    expect(store.caseSamples()).toEqual({});
    expect(store.dirty()).toBe(false);
  });

  it('keeps the typed key out of the configuration and forgets it when it is stored', () => {
    store.start('{"application":{"id":"team-x","baseUrl":"http://team-x"}}');
    saveTeamX();
    store.pendingKey.set('my-secret-key');
    expect(store.dirty()).toBe(true);
    expect(store.text()).not.toContain('my-secret-key');

    store.saveKey().subscribe();
    const request = http.expectOne('/api/applications/team-x/management-key');
    expect(request.request.body).toEqual({ key: 'my-secret-key' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    http
      .expectOne('/api/applications/team-x')
      .flush({ summary: summaryOf(), configuration: store.text() });

    expect(store.pendingKey()).toBe('');
    expect(store.keySaved()).toBe(true);
  });

  it('does not count a key that was saved for another address', () => {
    store.start('{"application":{"id":"team-x","baseUrl":"http://team-x"}}');
    store.summary.set(summaryOf());
    expect(store.keySaved()).toBe(true);

    store.set(['application', 'baseUrl'], 'http://other');

    expect(store.keySaved()).toBe(false);
  });

  it('marks invented values until somebody has pasted an answer', () => {
    store.start('{"money":{"unit":"MINOR"}}');
    expect(store.illustrative()).toBe(true);
    expect(store.valueAt(['seed'])).toBeUndefined();
    expect(store.seedText()).toContain('"price":1000');

    store.setSample('seed', '{"users":[]}');

    expect(store.illustrative()).toBe(false);
    expect(store.seedText()).toBe('{"users":[]}');
  });

  it('names a connected seed field after the field, and uses an existing connection', () => {
    store.start('{"seed":{"response":{"users":{"data":{"vehicleId":"/car_id"}}}}}');

    expect(store.connectSeedField('users', '/car_id')).toBe('user.data.vehicleId');
    expect(store.connectSeedField('users', '/plate')).toBe('user.data.plate');
    expect(store.connectSeedField('users', '/old/plate')).toBe('user.data.plate2');
    expect(store.valueAt(['seed', 'response', 'users', 'data'])).toEqual({
      vehicleId: '/car_id',
      plate: '/plate',
      plate2: '/old/plate',
    });
  });

  it('previews an undecided change without changing the configuration', () => {
    store.start('{"seed":{"request":{}}}');
    const before = store.text();

    store.previewWith(['seed', 'request', 'body'], { a: 1 }).subscribe();

    const { configuration } = http.expectOne('/api/previews').request.body as {
      configuration: string;
    };
    expect(JSON.parse(configuration)).toEqual({ seed: { request: { body: { a: 1 } } } });
    expect(store.text()).toBe(before);
  });
});
