import { metricOf, resourceOf } from '../../../shared/testing/infrastructure';
import { answersByPhase, minuteWindow, resourceView } from './resource-metrics';

describe('minuteWindow', () => {
  it('averages only the minutes completely inside the load, and finds the highest in every minute it touches', () => {
    // A load of 180 s that starts 10 s after a full minute: the minute around 20 runs from -10 to 50.
    const window = minuteWindow([-100, -40, 20, 80, 140, 200, 260], 180);

    expect(window.full).toEqual([80, 140]);
    expect(window.touching).toEqual([20, 80, 140, 200]);
  });

  it('has no full minute for a race, which is shorter than a minute', () => {
    const window = minuteWindow([-30, 30, 90], 5);

    expect(window.full).toEqual([]);
    expect(window.touching).toEqual([30]);
  });
});

describe('answersByPhase', () => {
  const answers = (id: string, values: (number | null)[]) =>
    metricOf({
      id,
      label: id,
      unit: 'requests/s',
      setting: null,
      kind: 'DERIVED',
      points: [-90, -30, 30, 90, 150, 210].map((second, index) => ({
        second,
        value: values[index],
      })),
    });

  it('keeps errors before the load apart from those during it, and counts per minute', () => {
    const resource = resourceOf({
      executions: [
        {
          executionId: 'sustained-1',
          metrics: [
            answers('answers2xx', [0.1, 4.5, 450, 450, 450, 0.05]),
            answers('answers5xx', [0, 1 / 60, 0, 0, 0, 0]),
          ],
        },
      ],
    });

    expect(answersByPhase(resourceView(resource, 'sustained-1'), 180)).toEqual([
      { label: '2xx', before: 276, during: 81_000, after: 3 },
      { label: '5xx', before: 1, during: 0, after: 0 },
    ]);
  });

  it('shows a phase without any value from Google as missing, never as zero', () => {
    const resource = resourceOf({
      executions: [
        {
          executionId: 'sustained-1',
          metrics: [answers('answers4xx', [null, null, 10, 10, 10, null])],
        },
      ],
    });

    expect(answersByPhase(resourceView(resource, 'sustained-1'), 180)).toEqual([
      { label: '4xx', before: null, during: 1_800, after: null },
    ]);
  });

  it('leaves out a class that Google did not report at all', () => {
    expect(answersByPhase(resourceView(resourceOf(), 'sustained-1'), 180)).toEqual([]);
  });
});

describe('resourceView', () => {
  it('shows the instances with their minimum and maximum, and how each value is aggregated', () => {
    const resource = resourceOf({
      configurations: [
        {
          capturedAt: '2026-12-20T09:59:00Z',
          moment: 'BEFORE_LOAD',
          settings: [
            { id: 'minInstances', label: 'Minimum instances', value: '3' },
            { id: 'maxInstances', label: 'Maximum instances', value: '10' },
          ],
          readAgainAt: [],
        },
      ],
      executions: [
        {
          executionId: 'sustained-1',
          metrics: [
            metricOf({
              id: 'instances',
              label: 'Instances, active and idle',
              unit: 'instances',
              setting: 'maxInstances',
              kind: 'DERIVED',
            }),
          ],
        },
      ],
    });

    const [row] = resourceView(resource, 'sustained-1').main;
    expect(row.configured).toBe('3 to 10 (minimum to maximum)');
    expect(row.aggregation).toBe('average');
  });
});
