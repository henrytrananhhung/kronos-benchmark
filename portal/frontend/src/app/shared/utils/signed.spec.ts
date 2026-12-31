import { changeInWords, signsInWords } from './signed';

describe('signsInWords', () => {
  it.each([
    ['user u1: closing -1000 instead of 0', 'user u1: closing 1000 below zero instead of 0'],
    ['closing -1000, below zero', 'closing 1000 below zero'],
    ['opening -5, seeded 0', 'opening 5 below zero, seeded 0'],
    ['Balance: -10 USD', 'Balance: 10 USD below zero'],
    ['Balance: USD -10.50.', 'Balance: USD 10.50 below zero.'],
    ['(-1,234.5)', '(1,234.5 below zero)'],
    ['load changed by -15%', 'load changed by 15% below zero'],
    ['took −2 ms', 'took 2 ms below zero'],
    ['{"balance":-7}', '{"balance":7 below zero}'],
  ])('writes the sign of "%s" in words', (stored, shown) => {
    expect(signsInWords(stored)).toBe(shown);
  });

  it.each([
    'Settled at 2026-12-27T02:13:01.184Z',
    'seconds 10-20: 86 of 100 sent',
    'reservation 7f-12 of user load-0001',
    'order -12ab and version 1.2.3-4',
    'Opening + deposits - charges = closing',
    '95.333% delivered, 14 planned operations not sent',
  ])('keeps "%s", which has no number below zero', (text) => {
    expect(signsInWords(text)).toBe(text);
  });

  it('says that open work shrinks, also in results of an older worker', () => {
    expect(signsInWords('Open operations grow by -3.2 per second, at most 15.0 are allowed')).toBe(
      'Open operations shrink by 3.2 per second, a growth of at most 15.0 is allowed',
    );
    expect(
      signsInWords('Open operations grow by -0.0 per second, at most 15.0 are allowed'),
    ).toContain('Open operations stay about the same,');
    expect(
      signsInWords('Open operations grow by -1.5 to 20.0 per second, at most 15.0 are proposed. X'),
    ).toBe(
      'Open operations change by between 1.5 fewer and 20.0 more per second, a growth of at most 15.0 is proposed. X',
    );
    const growing = 'Open operations grow by 20.0 per second, at most 15.0 are proposed';
    expect(signsInWords(growing)).toBe(growing);
  });
});

describe('changeInWords', () => {
  it('gives a difference its direction instead of a sign', () => {
    expect(changeInWords(8.04)).toBe('grew by 8.0 operations per second');
    expect(changeInWords(-3.21)).toBe('shrank by 3.2 operations per second');
    expect(changeInWords(-0.01)).toBe('stayed about the same');
  });
});
