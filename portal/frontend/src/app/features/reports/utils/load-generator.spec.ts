import { ExecutionResult } from '~/shared/models/result.model';
import { executionOf, metricsOf, raceOf, seriesOf } from '~/shared/testing/execution';
import { metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { generatorConclusion } from './load-generator';

const GENERATOR = {
  k6ExitCode: 0,
  peakCpuPercent: 99,
  peakMemoryMegabytes: 900,
  availableProcessors: 6,
  averageCpuPercent: 95,
  peakVUs: 200,
};

function execution(
  generator: Partial<NonNullable<ExecutionResult['generator']>> | null,
  metrics: Partial<NonNullable<ExecutionResult['metrics']>> = {},
  changes: Partial<ExecutionResult> = {},
): ExecutionResult {
  return executionOf({
    metrics: metricsOf(metrics),
    generator: generator && { ...GENERATOR, ...generator },
    ...changes,
  });
}

function nat(overall: number | null) {
  return resourceOf({
    executions: [{ executionId: 'sustained-1', metrics: [metricOf({ id: 'natDrops', overall })] }],
  });
}

describe('generatorConclusion', () => {
  it('finds no sign in a complete delivery, also with high use: no limit for that is approved', () => {
    expect(generatorConclusion(execution({}), nat(0))).toEqual({
      kind: 'NONE',
      alert: false,
      facts: [],
    });
  });

  it('takes dropped iterations as a sign only while fewer virtual users than allowed existed', () => {
    const dropped = { scheduled: 1_000, submitted: 990, dropped: 12 };
    const below = generatorConclusion(execution({ peakVUs: 200 }, dropped), null);
    expect(below.kind).toBe('SIGNS');
    expect(below.facts[0]).toContain('It had allocated 200 of at most 400');

    const busy = generatorConclusion(execution({ peakVUs: 400 }, dropped), null);
    expect(busy.kind).toBe('UNCLEAR');
    expect(busy.facts[0]).toContain('because all 400 virtual users were busy');

    const older = generatorConclusion(execution({ peakVUs: undefined }, dropped), null);
    expect(older.kind).toBe('UNCLEAR');
    expect(older.facts[0]).toContain('How many virtual users it had is not recorded');
  });

  it('claims no cause of dropped iterations, and says that they are of the whole test', () => {
    const dropped = { scheduled: 1_000, submitted: 990, dropped: 12 };
    for (const peakVUs of [200, 400]) {
      const [fact] = generatorConclusion(execution({ peakVUs }, dropped), null).facts;

      expect(fact).toContain('k6 dropped 12 iterations in the whole test, warm-up included');
      expect(fact).toContain('slow responses can be the cause: these numbers do not show which');
    }
  });

  it('names more open operations than prepared virtual users, but not for work finished later', () => {
    const dropped = { scheduled: 1_000, submitted: 990, dropped: 12 };
    const series = seriesOf(20, (second) => ({ outstanding: second === 3 ? 150 : 2 }));
    const words =
      'Up to 150 operations were open at the same time, more than the 100 virtual users';
    const facts = (metrics: object) =>
      generatorConclusion(execution({}, { ...dropped, ...metrics }), null).facts[0];

    expect(facts({ series })).toContain(words);
    expect(facts({ series, completion: {} })).not.toContain('operations were open');
    expect(facts({})).not.toContain('operations were open');
  });

  it('says of a race only what was dropped: each of its users has one virtual user', () => {
    const race = raceOf({
      metrics: metricsOf({ scheduled: 1_000, submitted: 999, dropped: 1 }),
      generator: GENERATOR,
    });

    expect(generatorConclusion(race, null).facts).toEqual([
      'k6 dropped 1 iteration in the whole test, warm-up included.',
    ]);
  });

  it('reads right when there is only one of something', () => {
    const facts = (generator: object, metrics: object, kronos: ReturnType<typeof nat> | null) => {
      const result = execution(generator, { scheduled: 1_000, submitted: 999, ...metrics });
      const workload = { ...result.workload, preAllocatedVUs: 1, maxVUs: 1 };
      return generatorConclusion({ ...result, workload }, kronos).facts;
    };

    expect(facts({ peakVUs: 1 }, { dropped: 1 }, nat(1))).toEqual([
      'Cloud NAT, the way of Kronos to the internet, dropped 1 packet in the minutes that touch the load.',
      expect.stringContaining(
        'dropped 1 iteration in the whole test, warm-up included, because the only virtual user was busy.',
      ),
    ]);
    expect(facts({}, { dropped: 0 }, null)).toEqual([
      '1 planned request was neither sent nor reported as dropped.',
    ]);
  });

  it.each([
    [
      'less than 5% of the load is missing',
      { scheduled: 1_000, submitted: 951, dropped: 49 },
      false,
    ],
    ['5% of the load is missing', { scheduled: 1_000, submitted: 950, dropped: 50 }, true],
  ])('stands out as a warning by the size of the shortfall: %s', (_, metrics, alert) => {
    const conclusion = generatorConclusion(execution({}, metrics), null);

    expect(conclusion.kind).toBe('SIGNS');
    expect(conclusion.alert).toBe(alert);
  });

  it('concludes nothing from invalid numbers, and says so', () => {
    const invalid = { scheduled: 10, submitted: -5, dropped: 0 };
    expect(generatorConclusion(execution({}, invalid), null)).toEqual({
      kind: 'UNCLEAR',
      alert: false,
      facts: ['The numbers of planned, sent and dropped requests are invalid.'],
    });
  });

  it.each([
    ['packets dropped by Cloud NAT', execution({}), nat(12), 'dropped 12 packets'],
    ['an error of k6', execution({ k6ExitCode: 107 }), null, 'error code 107'],
  ])('takes %s as a sign, which always stands out', (_, result, kronos, fact) => {
    const conclusion = generatorConclusion(result, kronos);
    expect(conclusion.kind).toBe('SIGNS');
    expect(conclusion.alert).toBe(true);
    expect(conclusion.facts.join()).toContain(fact);
  });

  it('blames nobody for requests without an answer', () => {
    const conclusion = generatorConclusion(
      execution({ transportErrors: { TIMEOUT: 3, CONNECTION: 1 } }),
      null,
    );
    expect(conclusion.kind).toBe('UNCLEAR');
    expect(conclusion.facts[0]).toContain('timeout 3, connection failed 1');
  });

  it('says so when nothing or only a part is recorded', () => {
    expect(generatorConclusion(executionOf({ metrics: null }), null).kind).toBe('NOT_RECORDED');
    expect(generatorConclusion(execution(null), null).kind).toBe('UNCLEAR');
    expect(
      generatorConclusion(execution({}, { scheduled: 10, submitted: 8, dropped: 0 }), null).kind,
    ).toBe('UNCLEAR');
  });
});
