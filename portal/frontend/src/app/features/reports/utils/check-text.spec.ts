import { affectedText, foundText } from './check-text';

describe('the texts of a check', () => {
  it('have the same numbers as the rest of the report', () => {
    expect(
      foundText('268942 of 270000 sent, k6 dropped 1072 in the whole test, 99.608% delivered'),
    ).toBe('268,942 of 270,000 sent, k6 dropped 1,072 in the whole test, 99.608% delivered');
    expect(foundText('80 reservations, 5000 accounts, 0 operations')).toBe(
      '80 reservations, 5,000 accounts, 0 operations',
    );
    expect(foundText('lowest balance -1000')).toBe('lowest balance 1,000 below zero');
  });

  it('keep times, addresses, decimals and IDs as they were recorded', () => {
    for (const text of [
      'Settled at 2026-12-16T05:00:24.878391753Z',
      'http://mock:8080/seed answered 503',
      'within 0.12345 ms',
      'batch 20261216-050504-ab7fb0',
      'reference 12345678901234567890',
    ]) {
      expect(foundText(text)).toBe(text);
    }
  });

  it('name no cause of a shortfall that the numbers do not show, and no missed target', () => {
    const recorded =
      '364 of 1000 sent, k6 dropped 668 in the whole test. Target not reached: 36.4% delivered, 636 planned operations not sent. k6 dropped these iterations, a limit of the load generator. Reported, not judged: it does not change the verdict';

    expect(foundText(recorded)).toBe(
      '364 of 1,000 sent, k6 dropped 668 in the whole test. Workload delivery: 36.4% delivered, 636 planned operations not sent. k6 dropped these iterations, because no virtual user was free. Too few virtual users, a limit of Kronos or slow responses can be the cause: these numbers do not show which. Reported, not judged: it does not change the verdict',
    );
  });

  it('keep what the worker says about requests without any record', () => {
    const recorded =
      'k6 dropped only 12, so 88 have no record and no known cause. The run needs a review before its numbers are used';

    expect(foundText(recorded)).toBe(recorded);
  });

  it('never change an ID among the affected records', () => {
    for (const text of [
      'space 39: users 1009, 1061',
      'reservation 12345 of user 1009: charged twice',
      'user 1009 has a deposit of 2000',
    ]) {
      expect(affectedText(text)).toBe(text);
    }
    expect(affectedText('seconds 0 to 10: 13927 of 15000 sent')).toBe(
      'seconds 0 to 10: 13,927 of 15,000 sent',
    );
    expect(affectedText('user 1009: closing -500')).toBe('user 1009: closing 500 below zero');
  });
});
