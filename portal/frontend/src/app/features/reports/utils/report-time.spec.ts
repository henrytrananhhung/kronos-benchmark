import {
  clockTime,
  elapsedTime,
  exactMiddle,
  momentInWords,
  partlyInside,
  phaseOf,
  sampleInWords,
  secondsInside,
  timeTicks,
  timeZoneAt,
} from './report-time';

const time = (iso: string) =>
  new Date(Date.parse(iso)).toLocaleTimeString('en-GB', { hour12: false });

describe('phaseOf', () => {
  it.each([
    [-1, 'PRE_LOAD'],
    [0, 'BENCHMARK'],
    [180, 'BENCHMARK'],
    [181, 'POST_LOAD'],
  ])('puts second %s of a load of 180 s into %s', (second, phase) => {
    expect(phaseOf(second, 180)).toBe(phase);
  });

  it.each([
    [-30, 'PRE_LOAD', 'ends where the load starts'],
    [-29, 'BENCHMARK', 'reaches one second into the load'],
    [209, 'BENCHMARK', 'starts in the last second of the load'],
    [210, 'POST_LOAD', 'starts where the load ends'],
  ])('puts the minute around second %s into %s, because it %s', (second, phase) => {
    expect(phaseOf(second, 180, 60)).toBe(phase);
  });

  it('does not lose a border to the calculation with parts of a second', () => {
    expect(phaseOf(-29.999, 180.137, 60)).toBe('BENCHMARK');
    expect(phaseOf(210.136, 180.137, 60)).toBe('BENCHMARK');
    expect(phaseOf(210.137, 180.137, 60)).toBe('POST_LOAD');
    expect(secondsInside(150.137, 180.137, 60)).toBe(60);
  });

  it('gives a race, which has hardly any length, the minute around it', () => {
    expect([-45, 15, 75].map((second) => phaseOf(second, 0, 60))).toEqual([
      'PRE_LOAD',
      'BENCHMARK',
      'POST_LOAD',
    ]);
  });
});

describe('secondsInside', () => {
  it('says how much of a minute lies inside the load', () => {
    expect([-44, 16, 76, 196, 256].map((second) => secondsInside(second, 180, 60))).toEqual([
      0, 46, 60, 14, 0,
    ]);
  });
});

describe('exactMiddle', () => {
  const start = Date.parse('2026-12-20T10:00:59.204Z');

  it('gives back the part of a second that the stored middle of a minute lost', () => {
    // The minute from 10:01:00 to 10:02:00 has its middle 30.796 s after the start, stored as 30.
    expect([-30, 30, 90].map((second) => exactMiddle(second, start, 60))).toEqual([
      -29.204, 30.796, 90.796,
    ]);
  });

  it('changes nothing that is exact, has no start, or is no minute of Google', () => {
    expect(exactMiddle(20, Date.parse('2026-12-20T10:00:10Z'), 60)).toBe(20);
    expect(exactMiddle(30, null, 60)).toBe(30);
    expect(exactMiddle(12, start, 60)).toBe(12);
  });
});

describe('momentInWords', () => {
  it('names the second only inside the benchmark, and never a second before it', () => {
    expect([-80, 0, 12.4, 180, 220].map((second) => momentInWords(second, 180))).toEqual([
      'Pre-load',
      'Second 0 of the benchmark',
      'Second 12 of the benchmark',
      'Second 180 of the benchmark',
      'Post-load',
    ]);
  });
});

describe('partlyInside', () => {
  it('is true only for a minute that the load touches without filling it', () => {
    expect([-44, 16, 76, 196, 256].map((second) => partlyInside(second, 180, 60))).toEqual([
      false,
      true,
      false,
      true,
      false,
    ]);
  });

  it('never calls a minute full while the length of the load is not known', () => {
    expect(partlyInside(16, 0, 60)).toBe(true);
  });
});

describe('sampleInWords', () => {
  it('tells a full minute of the load from one that it only touches', () => {
    expect([-44, 16, 76, 196, 256].map((second) => sampleInWords(second, 180, 60))).toEqual([
      '1-min sample, pre-load',
      '1-min sample, partly in the benchmark',
      '1-min sample, benchmark',
      '1-min sample, partly in the benchmark',
      '1-min sample, post-load',
    ]);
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

  it('loses no second to the calculation of a full clock time', () => {
    const odd = Date.parse('2026-12-20T10:00:10.204Z');
    const labels = timeTicks(0, 180, odd).map((tick) => clockTime(odd, tick));

    expect(labels[0]).toBe(time('2026-12-20T10:00:30Z'));
    expect(labels.every((label) => label.endsWith(':00') || label.endsWith(':30'))).toBe(true);
  });
});

describe('elapsedTime', () => {
  it('counts minutes and seconds, and never below zero', () => {
    expect([0, 9, 60, 166, -5].map(elapsedTime)).toEqual(['0:00', '0:09', '1:00', '2:46', '0:00']);
  });
});

describe('timeZoneAt', () => {
  it('names the distance to UTC, and not a place', () => {
    expect(timeZoneAt('2026-12-20T10:00:00Z')).toMatch(/^GMT([+-]\d+(:\d\d)?)?$/);
  });
});

describe('timeTicks', () => {
  it('labels full clock times, also before the load', () => {
    const start = Date.parse('2026-12-20T10:00:10Z');

    expect(timeTicks(-190, 290, start)).toEqual([-190, -130, -70, -10, 50, 110, 170, 230, 290]);
  });

  it('counts from the left edge when nobody knows when the load started', () => {
    expect(timeTicks(-20, 70, null)).toEqual([-20, -10, 0, 10, 20, 30, 40, 50, 60, 70]);
    expect(timeTicks(0, 15, null)).toEqual([0, 2, 4, 6, 8, 10, 12, 14]);
  });
});
