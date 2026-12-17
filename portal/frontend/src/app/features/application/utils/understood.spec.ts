import { understood } from './understood';

const SEED = {
  user: '{"userId":"1001","headers":{"Authorization":"Bearer [REDACTED]"},"data":{"car":12345678901234567890,"initialBalance":100},"initialBalanceMinor":10000}',
  space: '{"spaceId":12,"number":12,"data":{}}',
  booking:
    '{"open":true,"date":"2026-12-17","priceMinor":1005,"credentialsExpireAt":"2026-12-16T12:00:00Z"}',
  problem: null,
};

describe('understood', () => {
  const facts = (decimals = 2, seed = SEED) =>
    Object.fromEntries(
      understood(seed, 'USD', decimals).flatMap((part) =>
        part.facts.map(({ name, value }) => [name, value]),
      ),
    );

  it('tells in words what Java has read', () => {
    expect(facts()).toEqual({
      'User ID': '1001',
      'Opening balance': 'USD 100.00',
      Login: 'Authorization: Bearer •••',
      car: '"12345678901234567890"',
      'Space ID': '12',
      'Space number': '12',
      Open: 'Yes',
      Date: '2026-12-17',
      Price: 'USD 10.05',
      'Logins are valid until': '2026-12-16T12:00:00Z',
    });
  });

  it('leaves no value empty when the business APIs need no login', () => {
    const withoutLogin = facts(2, {
      ...SEED,
      user: '{"userId":"1001","headers":{},"data":{},"initialBalanceMinor":10000}',
      booking: '{"open":true,"date":"2026-12-17","priceMinor":1000}',
    });

    expect(withoutLogin['Login']).toBe('None');
    expect(withoutLogin).not.toHaveProperty('Logins are valid until');
    expect(Object.values(withoutLogin)).not.toContain('');
  });

  it('places the decimal point without calculating', () => {
    expect(facts(0)['Price']).toBe('USD 1005');
    expect(facts(5)['Price']).toBe('USD 0.01005');
  });

  it('says nothing when not everything could be read', () => {
    expect(understood(null, 'USD', 2)).toEqual([]);
    expect(understood({ ...SEED, problem: 'No users' }, 'USD', 2)).toEqual([]);
  });
});
