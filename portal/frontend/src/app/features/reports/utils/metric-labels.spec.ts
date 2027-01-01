import { metricLabel, settingLabel, unitLabel } from './metric-labels';

describe('metricLabel', () => {
  it('names a measurement by its ID, also in a report that stored an older label', () => {
    expect(
      metricLabel({ id: 'instances', label: 'Instances, active and idle', kind: 'DERIVED' }),
    ).toBe('Instance count');
    expect(metricLabel({ id: 'answers5xx', label: 'Answers 5xx', kind: 'DERIVED' })).toBe(
      'HTTP 5xx',
    );
  });

  it('never calls the concurrency an average, because Google records peaks', () => {
    const label = metricLabel({
      id: 'concurrency',
      label: 'Concurrent requests per instance, mean',
      kind: 'OBSERVED',
    });

    expect(label).toBe('Peak concurrency per instance');
  });

  it('marks an estimated percentile', () => {
    expect(metricLabel({ id: 'cpuP99', label: 'CPU, p99', kind: 'ESTIMATED' })).toBe(
      'CPU utilization, p99 (est.)',
    );
  });

  it('shows the stored label of a measurement that this version does not know', () => {
    expect(metricLabel({ id: 'queueDepth', label: 'Waiting messages', kind: 'OBSERVED' })).toBe(
      'Waiting messages',
    );
  });
});

describe('settingLabel', () => {
  it('names a limit as a maximum, and keeps the label of an unknown setting', () => {
    const concurrency = {
      id: 'concurrency',
      label: 'Requests at the same time per instance',
      value: '200',
    };
    expect(settingLabel('CLOUD_RUN', concurrency)).toBe('Max concurrency per instance');
    expect(settingLabel('CLOUD_RUN', { id: 'new', label: 'Something new', value: '1' })).toBe(
      'Something new',
    );
  });

  it('calls only the tier of a database a machine', () => {
    expect(settingLabel('CLOUD_SQL', { id: 'tier', label: 'Machine', value: 'x' })).toBe(
      'Machine type',
    );
    expect(settingLabel('REDIS', { id: 'tier', label: 'Tier', value: 'BASIC' })).toBe('Tier');
  });
});

describe('unitLabel', () => {
  it('shortens the units of the worker, and leaves out what the name already says', () => {
    expect(['requests/s', 'operations/s', 'instances', 'MB/s', '%'].map(unitLabel)).toEqual([
      'req/s',
      'IOPS',
      '',
      'MB/s',
      '%',
    ]);
  });
});
