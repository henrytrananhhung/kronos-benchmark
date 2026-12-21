import { clockTime, placeInLoad } from './time-chart.component';

const time = (iso: string) =>
  new Date(Date.parse(iso)).toLocaleTimeString('en-GB', { hour12: false });

describe('placeInLoad', () => {
  it.each([
    [-80, 'seconds before', '80 s before the measured load'],
    [0, 'the start', 'Second 0 of the measured load'],
    [180, 'the end', 'Second 180 of the measured load'],
    [220, 'seconds after', '40 s after the measured load'],
  ])('says where second %s lies: %s', (second, _, words) => {
    expect(placeInLoad(second, 180)).toBe(words);
  });

  it('names only the second without a load window', () => {
    expect(placeInLoad(-5, undefined)).toBe('Second -5');
  });
});

describe('clockTime', () => {
  const start = Date.parse('2026-12-20T10:00:10Z');

  it('gives the clock time of a second of the load', () => {
    expect(clockTime(start, 12)).toBe(time('2026-12-20T10:00:22Z'));
  });

  it('rounds the edges of a minute of Google to full minutes, which the stored second cuts short', () => {
    // The minute from 10:00:00 to 10:01:00 has its middle at second 20, or 19 once a fraction of the start is cut.
    expect(clockTime(start, 49, 60)).toBe(time('2026-12-20T10:01:00Z'));
    expect(clockTime(start, -11, 60)).toBe(time('2026-12-20T10:00:00Z'));
  });
});
