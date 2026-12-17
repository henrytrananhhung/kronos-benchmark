import { SETTINGS } from '../testing/workload-settings';
import { forEachOperation, MIX_INITIALS, OPERATIONS, operationsIn } from './operations';

describe('operations', () => {
  it('has the operations of the backend, in its order', () => {
    expect(OPERATIONS.map(({ name }) => name)).toEqual(['reserve', 'spaces', 'deposit']);
    expect(OPERATIONS.map(({ name }) => name)).toEqual(Object.keys(SETTINGS.recommended.mix));
  });

  it('keeps the short forms of a mix', () => {
    expect(MIX_INITIALS).toBe('R/S/D');
    expect(OPERATIONS.map(({ counted }) => counted)).toEqual([
      'reservations',
      'space reads',
      'deposits',
    ]);
  });

  it('gives one value for every operation', () => {
    expect(forEachOperation((name) => name.length)).toEqual({ reserve: 7, spaces: 6, deposit: 7 });
  });

  it('lists the operations of a mix in the order of the pages, whatever the order of the file', () => {
    expect(
      operationsIn({ deposit: 10, reserve: 70 }).map(({ name, value }) => [name, value]),
    ).toEqual([
      ['reserve', 70],
      ['deposit', 10],
    ]);
  });

  it('shows an unknown operation last and as it is', () => {
    expect(operationsIn({ refund: 5, spaces: 95 })).toEqual([
      { name: 'spaces', plural: 'Reading spaces', counted: 'space reads', value: 95 },
      { name: 'refund', plural: 'refund', counted: 'refund', value: 5 },
    ]);
  });
});
