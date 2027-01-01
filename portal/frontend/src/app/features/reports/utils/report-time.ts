import { whole } from '~/shared/utils/numbers';

/**
 * The times of a report. A reader sees clock times in the time zone of the browser, or the time since a named start, and
 * never a number of seconds before a moment.
 */

/** The parts of a time axis that is longer than the measured load. */
export type Phase = 'PRE_LOAD' | 'BENCHMARK' | 'POST_LOAD';

export const PHASES: Record<Phase, string> = {
  PRE_LOAD: 'Pre-load',
  BENCHMARK: 'Benchmark',
  POST_LOAD: 'Post-load',
};

/** Steps of a time axis that people read easily, in seconds. */
const TICK_STEPS = [1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1_800, 3_600];
const MOST_TICKS = 9;

/**
 * Where a moment lies, or a sample around it. A sample that only touches the measured load belongs to the benchmark. All
 * seconds count from the start of the measured load.
 */
export function phaseOf(second: number, load: number, sampleSeconds = 0): Phase {
  const half = sampleSeconds / 2;
  const end = Math.max(load, 0);
  if (sampleSeconds > 0 ? second + half <= 0 : second < 0) {
    return 'PRE_LOAD';
  }
  return (sampleSeconds > 0 ? second - half >= end : second > end) ? 'POST_LOAD' : 'BENCHMARK';
}

/** How many seconds of a sample lie inside the measured load. */
export function secondsInside(second: number, load: number, sampleSeconds: number): number {
  const half = sampleSeconds / 2;
  return Math.max(0, Math.min(second + half, load) - Math.max(second - half, 0));
}

/** "Second 12 of the benchmark", "Pre-load" or "Post-load". */
export function momentInWords(second: number, load: number): string {
  const phase = phaseOf(second, load);
  return phase === 'BENCHMARK'
    ? `Second ${whole(Math.floor(second))} of the benchmark`
    : PHASES[phase];
}

/** Whether a sample only touches the measured load. Only a full one says something about the load alone. */
export function partlyInside(second: number, load: number, sampleSeconds: number): boolean {
  return (
    phaseOf(second, load, sampleSeconds) === 'BENCHMARK' &&
    secondsInside(second, load, sampleSeconds) < sampleSeconds
  );
}

/** "1-min sample, partly in the benchmark", "1-min sample, benchmark" or "1-min sample, pre-load". */
export function sampleInWords(second: number, load: number, sampleSeconds: number): string {
  const name = sampleSeconds === 60 ? '1-min sample' : `${sampleSeconds}-s sample`;
  return partlyInside(second, load, sampleSeconds)
    ? `${name}, partly in the benchmark`
    : `${name}, ${PHASES[phaseOf(second, load, sampleSeconds)].toLowerCase()}`;
}

/**
 * The clock time of a second of the load, as "08:09:30", in the time zone of the reader like the rest of the page. With a
 * sample length, rounded to it: Google's minutes begin on the full minute, and the stored seconds are cut to whole ones.
 */
export function clockTime(start: number, second: number, sampleSeconds?: number): string {
  const step = sampleSeconds ? sampleSeconds * 1_000 : 1;
  return new Date(Math.round((start + second * 1_000) / step) * step).toLocaleTimeString('en-GB', {
    hour12: false,
  });
}

/** "2:46": minutes and seconds since the start of an axis, for results without recorded times. */
export function elapsedTime(seconds: number): string {
  const passed = Math.max(0, Math.round(seconds));
  return `${Math.floor(passed / 60)}:${String(passed % 60).padStart(2, '0')}`;
}

/** "GMT+7": how far the clock of the reader is from UTC at this moment. A clock change alters it. */
export function timeZoneAt(time: string | number): string {
  return (
    new Intl.DateTimeFormat('en-US', { timeZoneName: 'shortOffset' })
      .formatToParts(new Date(time))
      .find(({ type }) => type === 'timeZoneName')?.value ?? ''
  );
}

/**
 * The seconds of an axis that get a label: full clock times such as 08:10:00. Without a known start, full times since the
 * left edge of the axis.
 */
export function timeTicks(from: number, to: number, start: number | null): number[] {
  const step =
    TICK_STEPS.find((candidate) => (to - from) / candidate <= MOST_TICKS) ?? TICK_STEPS.at(-1)!;
  const origin = start === null ? -from : start / 1_000;
  const first = Math.ceil((from + origin) / step) * step - origin;
  const count = Math.floor((to - first) / step) + 1;
  return Array.from({ length: Math.max(0, count) }, (_, index) => first + index * step);
}
