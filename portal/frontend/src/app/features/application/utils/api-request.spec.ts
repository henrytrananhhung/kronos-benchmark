import { PreviewVariable } from '../models/preview.model';
import {
  buildOperation,
  placeOfIssue,
  readApiRequest,
  SeedField,
  suggestForApiRequest,
} from './api-request';
import { NOT_KEPT } from './pasted-request';

const BASE = 'http://host.docker.internal:9000';
const RESERVE: PreviewVariable[] = [
  { name: 'user.userId', sample: '1001' },
  { name: 'user.data.vehicleId', sample: '2001' },
  { name: 'space.spaceId', sample: '12' },
  { name: 'space.number', sample: '12' },
  { name: 'booking.date', sample: '"2026-12-17"' },
  { name: 'operation.uuid', sample: '"0b9f8a52-6c1e-4d8f-9f43-2a7d5e1c0b11"' },
  { name: 'batch.id', sample: '"b-1"' },
];
const DEPOSIT: PreviewVariable[] = [
  { name: 'deposit.amount', sample: '20' },
  { name: 'deposit.amountMinor', sample: '2000' },
  { name: 'deposit.amountText', sample: '"20.00"' },
  { name: 'operation.uuid', sample: '"0b9f8a52-6c1e-4d8f-9f43-2a7d5e1c0b11"' },
];

describe('api-request', () => {
  const suggested = (
    line: string,
    body: string,
    variables: PreviewVariable[],
    fields: SeedField[] = [],
    real = true,
  ) => {
    const { suggestions, alike } = suggestForApiRequest(
      readApiRequest(line, body, BASE).values,
      variables,
      fields,
      real,
    );
    return {
      chosen: Object.fromEntries(
        [...suggestions].map(([place, { value }]) => [
          place,
          'variable' in value ? value.variable : `field ${value.field.label}`,
        ]),
      ),
      alike: Object.fromEntries(alike),
    };
  };

  it('reads method, path values, URL parameters and body fields', () => {
    const read = readApiRequest(
      'put http://host.docker.internal:9000/v2/lots/12/claim?day=2026-12-17&mode=fast',
      '{ "car": { "id": 2001 }, "confirmed": true }',
      BASE,
    );

    expect(read.problem).toBeNull();
    expect(read.method).toBe('PUT');
    expect(read.path).toBe('/v2/lots/12/claim');
    expect(read.otherAddress).toBeNull();
    expect(read.values.map(({ place, name, value }) => [place, name, value])).toEqual([
      ['path:3', '/v2/lots/{12}/claim', 12],
      ['?day', 'day', '2026-12-17'],
      ['?mode', 'mode', 'fast'],
      ['/car/id', '/car/id', 2001],
      ['/confirmed', '/confirmed', true],
    ]);
  });

  it('takes only path and parameters from an address on another host', () => {
    const read = readApiRequest('GET https://api.citypark.example/v2/lots', '', BASE);

    expect(read.path).toBe('/v2/lots');
    expect(read.otherAddress).toBe('https://api.citypark.example');
    expect(read.values).toEqual([]);
    expect(readApiRequest('GET /v2/lots', '', BASE).otherAddress).toBeNull();
  });

  it('explains what is wrong with a request line', () => {
    expect(readApiRequest('', '{"a":1}', BASE).problem).toMatch(/method and the address first/);
    expect(readApiRequest('/v2/lots', '', BASE).problem).toMatch(/method, a space/);
    expect(readApiRequest('DELETE /v2/lots/1', '', BASE).problem).toMatch(/not DELETE/);
    expect(readApiRequest('GET lots', '', BASE).problem).toMatch(/start with \//);
    expect(readApiRequest('GET /v2/lots', '{"a":1}', BASE).problem).toMatch(
      /GET request has no body/,
    );
    expect(readApiRequest('POST /v2/lots', '{"a":', BASE).problem).toMatch(/not valid JSON/);
  });

  it('builds the operation with decisions and leaves undecided values as pasted', () => {
    const read = readApiRequest(
      'PUT /v2/lots/12/claim?day=2026-12-17',
      '{ "car": { "id": 2001 }, "confirmed": true }',
      BASE,
    );

    expect(
      buildOperation(read, {
        'path:3': '{{space.spaceId}}',
        '?day': '{{booking.date}}',
        '/car/id': '{{user.data.vehicleId}}',
      }),
    ).toEqual({
      method: 'PUT',
      path: '/v2/lots/{{space.spaceId}}/claim',
      query: { day: '{{booking.date}}' },
      body: { car: { id: '{{user.data.vehicleId}}' }, confirmed: true },
    });
  });

  it('suggests a UUID as unique request ID and the only date as booking date', () => {
    expect(
      suggested(
        'POST /top-ups',
        '{ "requestId": "6f1c2c1e-0a53-4c7e-9d0b-6a1f5f0e7b11", "day": "2026-12-17" }',
        RESERVE,
        [],
        false,
      ).chosen,
    ).toEqual({ '/requestId': 'operation.uuid', '/day': 'booking.date' });
  });

  it('suggests no booking date when the request has two dates', () => {
    expect(
      suggested('GET /v2/lots?from=2026-12-17&to=2026-12-18', '', RESERVE, [], false).chosen,
    ).toEqual({});
  });

  it('asks instead of choosing between space ID and space number with the same value', () => {
    const { chosen, alike } = suggested('PUT /v2/lots/12/claim', '{ "car": 2001 }', RESERVE);

    expect(chosen).toEqual({ '/car': 'user.data.vehicleId' });
    expect(alike).toEqual({ 'path:3': ['Space ID', 'Space number'] });
  });

  it('suggests a field of the Seed response that no request uses yet, when only it has the value', () => {
    const field: SeedField = {
      list: 'users',
      pointer: '/plate',
      label: 'accounts[].plate',
      value: 'AB-123',
    };

    expect(suggested('POST /claim', '{ "plate": "AB-123" }', RESERVE, [field]).chosen).toEqual({
      '/plate': 'field accounts[].plate',
    });
  });

  it('never suggests an amount, whatever its value', () => {
    const { chosen, alike } = suggested(
      'POST /top-ups',
      '{ "cents": 2000, "dollars": 20, "text": "20.00" }',
      DEPOSIT,
    );

    expect(chosen).toEqual({});
    expect(alike).toEqual({});
  });

  it('compares values only with a real Seed response, never with invented values', () => {
    expect(suggested('PUT /v2/lots/7/claim', '{ "car": 2001 }', RESERVE, [], false).chosen).toEqual(
      {},
    );
  });

  it('suggests nothing when two fields of the request have the same value', () => {
    expect(suggested('POST /claim', '{ "car": 2001, "vehicle": 2001 }', RESERVE).chosen).toEqual(
      {},
    );
  });

  it('suggests nothing for values that were not kept', () => {
    expect(suggested('POST /claim', `{ "car": "${NOT_KEPT}" }`, RESERVE).chosen).toEqual({});
  });

  it('finds the value that a finding of the backend is about', () => {
    const values = readApiRequest('GET /v2/lots/12?day=x', '', BASE).values;
    const root = '/operations/spaces';

    expect(placeOfIssue(`${root}/query/day`, root, values)).toBe('?day');
    expect(placeOfIssue(`${root}/path`, root, values)).toBe('path:3');
    expect(placeOfIssue(root, root, values)).toBeNull();
  });
});
