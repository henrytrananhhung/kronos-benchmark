import { ValidationIssue } from '../../../shared/models/validation-issue.model';
import {
  firstOpenStep,
  idFrom,
  inWords,
  nameOf,
  openPoints,
  sectionState,
  stepState,
  withKey,
} from './setup';

function missing(place: string): ValidationIssue {
  return { severity: 'ERROR', location: '', message: 'Missing', hint: null, missing: place };
}

function found(location: string, message: string, severity: 'ERROR' | 'WARNING' = 'ERROR') {
  return { severity, location, message, hint: null, missing: null };
}

describe('setup', () => {
  it('lists what a missing group contains, in the order of the pages', () => {
    const points = openPoints([
      missing('/operations'),
      missing('/seed/response/booking'),
      missing('/application/baseUrl'),
    ]);

    expect(points.map(({ step, text }) => [step, text])).toEqual([
      ['connection', 'Address of your application is missing'],
      ['test-data', 'Booking is open is missing'],
      ['test-data', 'Booking date is missing'],
      ['test-data', 'Price of a reservation is missing'],
      ['apis', '“Reserve a space” is not described yet'],
      ['apis', '“View the spaces” is not described yet'],
      ['apis', '“Deposit money” is not described yet'],
    ]);
    expect(points[1].link).toEqual({ part: 'answer' });
    expect(points[4].link).toEqual({ api: 'reserve', part: 'request' });
  });

  it('asks for the ID only when there is a name, because the name becomes the ID', () => {
    const texts = (issues: ValidationIssue[]) => openPoints(issues).map(({ text }) => text);

    expect(texts([missing('/application/id'), missing('/application/name')])).toEqual([
      'Name of your application is missing',
    ]);
    expect(texts([missing('/application/id')])).toEqual([
      'Short ID of your application is missing',
    ]);
  });

  it('counts a missing key as part of the connection', () => {
    expect(stepState('connection', [], false)).toEqual({ kind: 'open', label: '1 to do' });
    expect(stepState('connection', [], true)).toEqual({ kind: 'done', label: 'Complete' });
    expect(stepState('test-data', [], false).kind).toBe('done');
    expect(withKey(openPoints([missing('/operations')]), false)[0].text).toContain(
      'Management key',
    );
  });

  it('never calls a step complete while something in it is wrong', () => {
    const points = openPoints([
      missing('/operations/deposit'),
      found('/operations/reserve/path', 'Must start with "/"'),
    ]);

    expect(stepState('apis', points, true)).toEqual({ kind: 'wrong', label: '1 to correct' });
  });

  it('accepts a step that only has recommendations', () => {
    const points = openPoints([found('/operations/reserve', 'No correlation', 'WARNING')]);

    expect(points[0].kind).toBe('hint');
    expect(stepState('apis', points, true).kind).toBe('done');
  });

  it('counts what is left in one part of a page, and nothing of its neighbours', () => {
    const points = withKey(
      openPoints([
        missing('/seed/response/booking'),
        found('/seed/request/body/batch', 'Unknown value'),
        missing('/application/baseUrl'),
      ]),
      false,
    );

    expect(sectionState(points, ['/seed/response'])).toEqual({ kind: 'open', label: '3 to do' });
    expect(sectionState(points, ['/seed/request'])).toEqual({
      kind: 'wrong',
      label: '1 to correct',
    });
    expect(sectionState(points, ['/seed/res'])).toEqual({ kind: 'done', label: 'Complete' });
    expect(sectionState(points, ['/managementKey']).label).toBe('1 to do');
    expect(sectionState(points, ['/application', '/managementKey']).label).toBe('2 to do');
  });

  it('finds the first open step', () => {
    expect(firstOpenStep([missing('/operations')], true)).toBe('apis');
    expect(firstOpenStep([missing('/operations')], false)).toBe('connection');
    expect(firstOpenStep([], true)).toBeNull();
  });

  it('uses the words of the pages instead of places and placeholders', () => {
    expect(nameOf('/seed/response/users/items')).toBe('List of users');
    expect(nameOf('/operations/reserve/body/car/id')).toBe('“Reserve a space”, body car.id');
    expect(nameOf('/seed/request/body/page/from')).toBe('Request of your Seed API, page.from');
    expect(nameOf('')).toBe('Configuration');
    expect(inWords('"{{batch.id}}" is not used')).toBe('“Test batch ID” is not used');
  });

  it.each([
    ['CityPark', 'citypark'],
    ['Città Park 2', 'citta-park-2'],
    ['Bãi đỗ xe Đông', 'bai-do-xe-dong'],
    ['  A!  ', 'app-a'],
    ['***', ''],
  ])('makes an ID from the name %s', (name, id) => {
    expect(idFrom(name)).toBe(id);
  });
});
