import { TestBed } from '@angular/core/testing';
import { Infrastructure } from '~/shared/models/monitoring.model';
import { Completion, ExecutionResult } from '~/shared/models/result.model';
import {
  checkOf,
  executionOf,
  metricsOf,
  operationMetricsOf,
  raceOf,
  seriesOf,
} from '~/shared/testing/execution';
import { infrastructureOf } from '~/shared/testing/infrastructure';
import { cellsOf, wordsOf } from '~/shared/testing/text';
import { ChartListComponent } from '../chart-list/chart-list.component';
import { stubCharts } from '../time-chart/time-chart.stub';
import { ReportAppendixComponent } from './report-appendix.component';

const TIMING = {
  loadStartedAt: '2026-12-20T09:59:30Z',
  measuredFrom: '2026-12-20T10:00:00Z',
  measuredTo: '2026-12-20T10:00:20Z',
  loadEndedAt: '2026-12-20T10:00:21Z',
};

describe('ReportAppendixComponent', () => {
  beforeEach(() => stubCharts(ChartListComponent));

  function show(
    execution: ExecutionResult,
    infrastructure: Infrastructure | null = null,
    explained = true,
  ) {
    const fixture = TestBed.createComponent(ReportAppendixComponent);
    fixture.componentRef.setInput('execution', execution);
    fixture.componentRef.setInput('infrastructure', infrastructure);
    fixture.componentRef.setInput('explained', explained);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const details = [...element.querySelectorAll<HTMLDetailsElement>('details.report-details')];
    return {
      element,
      details,
      titles: details.map((one) => wordsOf(one.querySelector('summary'))),
      conditions: wordsOf(element.querySelector('.conditions')),
    };
  }

  it('holds the evidence in closed parts, and only those that have something to show', () => {
    const matches = { BY_ID: 80, BY_REQUEST: 1, AMBIGUOUS: 2, MISSING: 3 };
    const { titles, details } = show(
      executionOf({ matching: { reservations: matches, deposits: matches } }),
      infrastructureOf(),
    );

    expect(titles).toEqual([
      'All checks 1 passed',
      'Stored records and matching',
      'Test conditions',
      'Infrastructure details: all metrics, every minute, configuration snapshots',
      'Course of the load: every 10 seconds and every second',
    ]);
    expect(details.some(({ open }) => open)).toBe(false);

    expect(show(executionOf(), infrastructureOf(), false).titles).toContain(
      'Infrastructure details: all metrics, every minute',
    );
    const unfinished = executionOf({ checks: [], metrics: null });
    expect(show(unfinished, infrastructureOf({ resources: [] })).titles).toEqual([
      'Test conditions',
    ]);
  });

  it('never counts a check that does not apply as passed', () => {
    const { titles, element } = show(
      executionOf({
        checks: [
          checkOf('reservation.board'),
          checkOf('financial.price', { status: 'NOT_APPLICABLE' }),
          checkOf('financial.deposits', { status: 'NOT_APPLICABLE' }),
        ],
      }),
    );

    expect(titles[0]).toBe('All checks 1 passed · 2 not applicable');
    expect(wordsOf(element)).toContain('Not applicable: not part of this workload, so not tested.');
    expect(element.querySelectorAll('kronos-checks-table td:first-child')).toHaveLength(3);
  });

  it('shows how the responses were matched with the stored records', () => {
    const matches = { BY_ID: 70, BY_REQUEST: 1, AMBIGUOUS: 2, MISSING: 7 };
    const { element } = show(
      executionOf({
        matching: { reservations: matches, deposits: { ...matches, BY_ID: 20 } },
        checks: [
          checkOf('reconciliation.audit-complete', { actual: '80 reservations, 5000 accounts' }),
        ],
      }),
    );

    expect(cellsOf(element.querySelector('table.records')).slice(1)).toEqual([
      ['Reservations', '80', '70', '1', '2', '7'],
      ['Deposits', '20', '20', '1', '2', '7'],
    ]);
    expect(wordsOf(element)).toContain(
      'Stored, as the audit reports it: 80 reservations, 5,000 accounts.',
    );
  });

  it('says that the matching covers the whole test, when more was matched than the measured load had', () => {
    const matches = { BY_ID: 91, BY_REQUEST: 0, AMBIGUOUS: 0, MISSING: 0 };
    const { element } = show(
      executionOf({ matching: { reservations: matches, deposits: { ...matches, BY_ID: 20 } } }),
    );
    const table = element.querySelector('table.records')!;

    expect(cellsOf(table)[0]).toEqual([
      'Operation',
      'Successful, measured load',
      'Matched by ID',
      'Concluded',
      'Ambiguous',
      'Not found',
    ]);
    expect(cellsOf(table)[1].slice(0, 3)).toEqual(['Reservations', '80', '91']);
    expect(wordsOf(element)).toContain(
      'Every successful reservation and deposit of the whole test was compared with the stored records, also one that Kronos sent after the measured load.',
    );
  });

  it('says which operation was no part of the workload, and never calls it a missing number', () => {
    const nothing = { BY_ID: 0, BY_REQUEST: 0, AMBIGUOUS: 0, MISSING: 0 };
    const matching = { reservations: { ...nothing, BY_ID: 80 }, deposits: nothing };
    const rowsOf = (execution: ExecutionResult) =>
      cellsOf(show(execution).element.querySelector('table.records')).slice(1);

    expect(rowsOf(raceOf({ matching }))).toEqual([
      ['Reservations', '80', '80', '0', '0', '0'],
      ['Deposits', 'Not part of this workload'],
    ]);
    expect(rowsOf(executionOf({ matching, metrics: null }))).toEqual([
      ['Reservations', 'Not recorded', '80', '0', '0', '0'],
      ['Deposits', 'Not recorded', '0', '0', '0', '0'],
    ]);
  });

  it('says where the latencies of every second end when work is finished later', () => {
    const note = 'The latencies end when a request was answered or accepted';
    const completion = {} as Completion;

    expect(wordsOf(show(executionOf({ metrics: metricsOf({ completion }) })).element)).toContain(
      note,
    );
    expect(wordsOf(show(executionOf()).element)).not.toContain(note);
  });

  it('shows the conditions of the test with their times', () => {
    const { conditions } = show(
      executionOf({
        timing: TIMING,
        preparation: { operations: 250, planBytes: 9_000, durationMillis: 1_240 },
        cleanup: { confirmed: false, detail: 'The application did not answer' },
        notes: ['Difference: -4 ms'],
      }),
    );

    expect(conditions).toContain('Preparation 250 requests in 1.2 s');
    expect(conditions).toMatch(/Warm-up, not measured \d\d:59:30, 5 s at 10 req\/s/);
    expect(conditions).toMatch(/Measured load \d\d:00:00 to \d\d:00:20/);
    expect(conditions).toMatch(/Load ended \d\d:00:21/);
    expect(conditions).toContain('Virtual users 100 prepared, max 400');
    expect(conditions).toContain('Cleanup ?Not confirmed The application did not answer');
    expect(conditions).toContain('Batch ID run-1-sustained-1');
    expect(conditions).toContain('Notes Difference: 4 ms below zero');
  });

  it('has no batch and no cleanup in a shared report, and says when the cleanup was not reached', () => {
    expect(show(executionOf({ batchId: undefined })).conditions).not.toMatch(/Batch|Cleanup/);
    expect(show(executionOf({ cleanup: null })).conditions).toContain('Cleanup Not reached');
  });

  it('shows every block and every second, with the clock time where it is recorded', () => {
    const series = seriesOf(20, (second) =>
      second === 12 ? { submitted: 7, errors: 2, p95: null, p99: null, outstanding: 4 } : {},
    );
    const { element } = show(executionOf({ timing: TIMING, metrics: metricsOf({ series }) }));

    const blocks = cellsOf(element.querySelector('table.blocks'));
    expect(blocks[0][1]).toMatch(/^Start \((GMT|UTC).*\)$/);
    expect(blocks[2][1]).toMatch(/^\d\d:00:10$/);
    expect(blocks[2].filter((_, index) => index !== 1)).toEqual([
      '10 to 20',
      '100',
      '97',
      '97.00%',
      '100',
      '2',
      '30.0',
      '4',
    ]);
    const second = cellsOf(element.querySelector('.seconds table'))[13];
    expect(second[1]).toMatch(/^\d\d:00:12$/);
    expect(second.filter((_, index) => index !== 1)).toEqual([
      '12',
      '10',
      '7',
      '10',
      '4',
      '2',
      '5.0',
      'No value',
      'No value',
    ]);

    const almost = seriesOf(20, () => ({ scheduled: 1_481, submitted: 1_407 }));
    const other = show(executionOf({ metrics: metricsOf({ series: almost }) })).element;
    expect(cellsOf(other.querySelector('table.blocks'))[1].slice(0, 4)).toEqual([
      '0 to 10',
      '14,810',
      '14,070',
      '95.003%',
    ]);
  });

  it('names what the seconds count, and shows no latency of a failed connection', () => {
    const titles = (execution: ExecutionResult) => {
      const { element } = show(execution);
      return [
        cellsOf(element.querySelector('table.blocks'))[0],
        cellsOf(element.querySelector('.seconds table'))[0],
      ];
    };
    titles(executionOf()).forEach((columns) => {
      expect(columns).toContain('Completed');
      expect(columns).toContain('Unexpected errors');
      expect(columns).not.toContain('Errors');
    });

    const total = operationMetricsOf(200, { SUCCESS: 180, UNKNOWN: 20 });
    const series = seriesOf(20, (at) => (at < 10 ? { errors: 2, p50: 0, p95: 0, p99: 0 } : {}));
    const unanswered = executionOf({ metrics: metricsOf({ total, series }) });
    titles(unanswered).forEach((columns) => {
      expect(columns).toContain('Ended');
      expect(columns).not.toContain('Completed');
    });
    const { element } = show(unanswered);
    expect(cellsOf(element.querySelector('table.blocks'))[1].slice(-3)).toEqual([
      '20',
      'No response',
      '0',
    ]);
    expect(cellsOf(element.querySelector('.seconds table'))[1].slice(-3)).toEqual(
      Array.from({ length: 3 }, () => 'No response'),
    );
    expect(wordsOf(element)).toContain('Ended also counts requests without a response (20)');
    expect(wordsOf(show(executionOf()).element)).not.toContain('without a response');
  });

  it('counts the seconds without a time in an older result, and has no course for a race', () => {
    const { element } = show(executionOf());
    expect(cellsOf(element.querySelector('.seconds table'))[1].slice(0, 2)).toEqual(['0', '10']);

    expect(show(raceOf()).element.querySelector('.seconds')).toBeNull();
  });
});
