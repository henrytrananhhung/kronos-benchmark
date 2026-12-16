import { JsonValue } from './json-document';
import {
  describeRule,
  meaningOf,
  moveBefore,
  removeCase,
  shadowedBy,
  writeCase,
} from './response-cases';

const LOAD = { as: 'CAPACITY_ERROR', status: [429, 503] };

describe('response-cases', () => {
  const order = (rules: JsonValue[]) => rules.map(meaningOf);

  it('writes cases in the order of custom-api.json, before the rules for too much load', () => {
    let rules: JsonValue[] = [LOAD];
    rules = writeCase(rules, 'SUCCESS', [200], { '/result': 'OK' });
    rules = writeCase(rules, 'REJECTED:SPACE_TAKEN', [200], {});
    rules = writeCase(rules, 'REJECTED:SPACE_TAKEN', [200], {
      '/result': 'DENIED',
      '/why': 'OCCUPIED',
    });

    expect(rules).toEqual([
      { as: 'SUCCESS', status: [200], where: { '/result': 'OK' } },
      {
        as: 'REJECTED',
        reason: 'SPACE_TAKEN',
        status: [200],
        where: { '/result': 'DENIED', '/why': 'OCCUPIED' },
      },
      LOAD,
    ]);
  });

  it('puts a new case before an earlier rule that would always catch it', () => {
    const rules = writeCase(
      [{ as: 'SUCCESS', status: [200] }, LOAD],
      'REJECTED:SPACE_TAKEN',
      [200],
      { '/why': 'OCCUPIED' },
    );

    expect(order(rules)).toEqual(['REJECTED:SPACE_TAKEN', 'SUCCESS', 'CAPACITY_ERROR']);
  });

  it('keeps further fields of a rule when its case changes', () => {
    const rules = writeCase(
      [{ as: 'SUCCESS', status: [201], whereHeader: { 'X-Result': 'OK' } }],
      'SUCCESS',
      [200],
      {},
    );

    expect(rules).toEqual([{ as: 'SUCCESS', status: [200], whereHeader: { 'X-Result': 'OK' } }]);
  });

  it('finds a case that an earlier rule always catches', () => {
    const rules: JsonValue[] = [
      { as: 'SUCCESS', status: [200, 201] },
      { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [200], where: { '/why': 'OCCUPIED' } },
      { as: 'REJECTED', reason: 'OTHER', status: [409] },
    ];

    expect(shadowedBy(rules, 1)).toBe(0);
    expect(shadowedBy(rules, 2)).toBe(-1);
    expect(order(moveBefore(rules, 1, 0))).toEqual([
      'REJECTED:SPACE_TAKEN',
      'SUCCESS',
      'REJECTED:OTHER',
    ]);
  });

  it('does not report a rule whose conditions differ from the earlier one', () => {
    const rules: JsonValue[] = [
      { as: 'SUCCESS', status: [200], where: { '/result': 'OK' } },
      { as: 'REJECTED', reason: 'SPACE_TAKEN', status: [200], where: { '/result': 'DENIED' } },
      { as: 'REJECTED', reason: 'OTHER', status: [200], where: { '/result': ['OK', 'DENIED'] } },
    ];

    expect(shadowedBy(rules, 1)).toBe(-1);
    expect(shadowedBy(rules, 2)).toBe(-1);
  });

  it('removes only the first rule of a case', () => {
    const rules = removeCase(
      [{ as: 'SUCCESS', status: [200] }, { as: 'SUCCESS', status: [201] }, LOAD],
      'SUCCESS',
    );

    expect(rules).toEqual([{ as: 'SUCCESS', status: [201] }, LOAD]);
  });

  it('describes a rule in words', () => {
    expect(
      describeRule({
        as: 'REJECTED',
        status: [200, 409],
        where: { '/data/result': 'DENIED' },
        whereHeader: { 'X-Code': ['A', 'B'] },
      }),
    ).toBe('200, 409 · data.result is DENIED, header X-Code is A, B');
  });
});
