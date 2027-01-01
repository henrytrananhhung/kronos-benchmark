import { TestBed } from '@angular/core/testing';
import { ExecutionResult } from '~/shared/models/result.model';
import { executionOf, raceOf } from '~/shared/testing/execution';
import { wordsOf } from '~/shared/testing/text';
import { BenchmarkConfigurationComponent } from './benchmark-configuration.component';

describe('BenchmarkConfigurationComponent', () => {
  function rows(...executions: ExecutionResult[]): string[] {
    const fixture = TestBed.createComponent(BenchmarkConfigurationComponent);
    fixture.componentRef.setInput('executions', executions);
    fixture.detectChanges();
    return [...(fixture.nativeElement as HTMLElement).querySelectorAll('.row')].map(wordsOf);
  }
  const workloadOf = (execution: ExecutionResult, changes: object): ExecutionResult => ({
    ...execution,
    workload: { ...execution.workload, ...changes },
  });

  it('shows what a constant load was told to do', () => {
    const [row] = rows(workloadOf(executionOf(), { ratePerSecond: 1_500, durationSeconds: 180 }));

    expect(row).toContain('Request rate 1,500 req/s');
    expect(row).toContain('Duration 180 s');
    expect(row).toContain('Users 500');
    expect(row).toContain('Parking spaces 80');
    expect(row).toContain('Workload mix 70% reservations, 20% space reads, 10% deposits');
  });

  it('has neither a rate nor a duration for a race', () => {
    const [row] = rows(raceOf());

    expect(row).toContain('Start All users at the same time');
    expect(row).toContain('Workload mix 100% reservations');
    expect(row).not.toMatch(/Request rate|Duration/);
  });

  it('shows the same configuration of several workloads once, and a different one apart', () => {
    const sustained = executionOf();
    const all = rows(
      raceOf(),
      sustained,
      workloadOf(sustained, { id: 'sustained-2' }),
      workloadOf(sustained, { id: 'sustained-3', users: 50 }),
    );

    expect(all).toHaveLength(3);
    expect(all[1]).toMatch(/^sustained-1, sustained-2 Request rate/);
    expect(all[2]).toMatch(/^sustained-3 Request rate/);
  });

  it('says what an older result did not record', () => {
    const [row] = rows(workloadOf(executionOf(), { mix: undefined, durationSeconds: undefined }));

    expect(row).toContain('Duration Not recorded');
    expect(row).toContain('not recorded in this older result');
  });
});
