import { exampleAnswer, standardAnswer } from './example-values';
import { getAt } from './json-document';
import { readMapping } from './kronos-values';

describe('example-values', () => {
  const mapping = readMapping({
    credentialsExpireAt: '/until',
    booking: { open: '/window/isOpen', date: '/window/day', price: '/window/fee' },
    spaces: { items: '/slots', spaceId: '/ref', number: '/label' },
    users: {
      items: '/accounts',
      userId: '/id',
      headers: { 'X-Token': { path: '/login/token' } },
      data: { initialBalance: '/balance', vehicleId: '/car_id' },
    },
  });

  it('invents an answer that has every connected field', () => {
    expect(exampleAnswer(mapping, false)).toEqual({
      until: '2026-12-16T12:00:00Z',
      window: { isOpen: true, day: '2026-12-17', fee: 10 },
      slots: [{ ref: 12, label: 12 }],
      accounts: [{ balance: 100, car_id: 2001, login: { token: 'example-login' }, id: 1001 }],
    });
  });

  it('writes amounts in the chosen unit', () => {
    expect(getAt(exampleAnswer(mapping, true), ['window', 'fee'])).toBe(1000);
    expect(getAt(standardAnswer([], [], true), ['booking', 'price'])).toBe(1000);
  });

  it('leaves out what is not connected yet', () => {
    expect(exampleAnswer(readMapping({ booking: { date: '/day' } }), false)).toEqual({
      day: '2026-12-17',
    });
  });

  it('gives the standard answer the fields that the business requests use', () => {
    const answer = standardAnswer(['plate'], ['zone'], false);

    expect(getAt(answer, ['users', '0', 'data', 'plate'])).toBe('example-plate');
    expect(getAt(answer, ['spaces', '0', 'data', 'zone'])).toBe('example-zone');
  });
});
