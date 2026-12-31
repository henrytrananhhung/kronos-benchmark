import { TestBed } from '@angular/core/testing';
import { clockTime, placeInLoad, secondLabel, TimeChartComponent } from './time-chart.component';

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

  it('names only the second without a load window, and never a negative one', () => {
    expect(placeInLoad(5, undefined)).toBe('Second 5');
    expect(placeInLoad(-5, undefined)).toBe('5 s before the start');
  });
});

describe('secondLabel', () => {
  it('says "before" instead of a minus on the axis and in the tables', () => {
    expect([-60, 0, 1_200].map(secondLabel)).toEqual(['60 before', '0', '1,200']);
  });
});

describe('TimeChartComponent', () => {
  /** The chart itself needs a canvas, which the test browser does not have. */
  function noteOf(values: (number | null)[]): string {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const fixture = TestBed.createComponent(TimeChartComponent);
    fixture.componentRef.setInput('title', 'Open operations');
    fixture.componentRef.setInput('unit', 'operations');
    fixture.componentRef.setInput('lines', [{ label: 'Open', values }]);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent.replace(/\s+/g, ' ');
  }

  afterEach(() => vi.restoreAllMocks());

  it('leaves out values below zero and says so, instead of drawing them', () => {
    expect(noteOf([1, -2, null, -3])).toContain('Left out: 2 invalid measurements, below zero.');
    expect(noteOf([1, 0, null])).not.toContain('Left out');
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
