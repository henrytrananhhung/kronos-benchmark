import { ExecutionResult } from '~/shared/models/result.model';
import { metricOf, resourceOf } from '~/shared/testing/infrastructure';
import { generatorConclusion } from './load-generator';

const GENERATOR = {
  k6ExitCode: 0,
  peakCpuPercent: 99,
  peakMemoryMegabytes: 900,
  availableProcessors: 6,
  averageCpuPercent: 95,
  peakVUs: 1_500,
};

function execution(
  generator: Partial<NonNullable<ExecutionResult['generator']>> | null,
  metrics: { scheduled: number; submitted: number; dropped: number } | null = {
    scheduled: 1_000,
    submitted: 1_000,
    dropped: 0,
  },
): ExecutionResult {
  return {
    workload: { id: 'sustained-1', type: 'SUSTAINED', maxVUs: 4_000 },
    metrics,
    generator: generator && { ...GENERATOR, ...generator },
  } as ExecutionResult;
}

function nat(overall: number | null) {
  return resourceOf({
    executions: [{ executionId: 'sustained-1', metrics: [metricOf({ id: 'natDrops', overall })] }],
  });
}

describe('generatorConclusion', () => {
  it('finds no sign in a complete delivery, also with high use: no limit for that is approved', () => {
    expect(generatorConclusion(execution({}), nat(0))).toEqual({ kind: 'NONE', facts: [] });
  });

  it('names dropped operations as a sign only while virtual users were free', () => {
    const dropped = { scheduled: 1_000, submitted: 990, dropped: 10 };
    const free = generatorConclusion(execution({ peakVUs: 2_000 }, dropped), null);
    expect(free.kind).toBe('SIGNS');
    expect(free.facts[0]).toContain('only 2,000 of 4,000 virtual users');

    const busy = generatorConclusion(execution({ peakVUs: 4_000 }, dropped), null);
    expect(busy.kind).toBe('UNCLEAR');
    expect(busy.facts[0]).toContain('slow answers of the application');

    const older = generatorConclusion(execution({ peakVUs: undefined }, dropped), null);
    expect(older.kind).toBe('UNCLEAR');
  });

  it('concludes nothing from invalid numbers, and says so', () => {
    const invalid = { scheduled: 10, submitted: -5, dropped: 0 };
    expect(generatorConclusion(execution({}, invalid), null)).toEqual({
      kind: 'UNCLEAR',
      facts: ['The numbers of planned, sent and dropped operations are invalid.'],
    });
  });

  it.each([
    ['packets dropped by Cloud NAT', execution({}), nat(12), 'dropped 12 packets'],
    ['an error of k6', execution({ k6ExitCode: 107 }), null, 'error code 107'],
  ])('takes %s as a sign', (_, result, kronos, fact) => {
    const conclusion = generatorConclusion(result, kronos);
    expect(conclusion.kind).toBe('SIGNS');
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
    expect(generatorConclusion(execution(null, null), null).kind).toBe('NOT_RECORDED');
    expect(generatorConclusion(execution(null), null).kind).toBe('UNCLEAR');
    expect(
      generatorConclusion(execution({}, { scheduled: 10, submitted: 8, dropped: 0 }), null).kind,
    ).toBe('UNCLEAR');
  });
});
