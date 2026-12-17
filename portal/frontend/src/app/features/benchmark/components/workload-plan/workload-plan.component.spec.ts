import { TestBed } from '@angular/core/testing';
import { WorkloadPreview } from '../../../../shared/models/workload.model';
import { SETTINGS } from '../../../../shared/testing/workload-settings';
import { WorkloadPlanComponent } from './workload-plan.component';

describe('WorkloadPlanComponent', () => {
  const plan = (mix: object, planned: object, executions = 1) =>
    ({
      executions: Array.from({ length: executions }, (_, index) => ({
        ...SETTINGS.trial,
        id: `sustained-${index + 1}`,
        mix,
        planned,
      })),
      scheduledOperations: 600,
      planned,
    }) as unknown as WorkloadPreview;

  function rows(preview: WorkloadPreview): string[][] {
    const fixture = TestBed.createComponent(WorkloadPlanComponent);
    fixture.componentRef.setInput('preview', preview);
    fixture.detectChanges();
    const table = (fixture.nativeElement as HTMLElement).querySelector('table')!;
    return [...table.rows].map((row) => [...row.cells].map((cell) => cell.textContent!.trim()));
  }

  it('shows the plan of the parking operations with the same headings as before', () => {
    const [head, first, , foot] = rows(
      plan({ reserve: 70, spaces: 20, deposit: 10 }, { reserve: 1210, spaces: 60, deposit: 30 }, 2),
    );
    expect(head.slice(4)).toEqual([
      'Mix (R/S/D)',
      'Scheduled',
      'Reservations',
      'Space reads',
      'Deposits',
    ]);
    expect(first.slice(4)).toEqual(['70/20/10', '300', '1,210', '60', '30']);
    expect(foot).toEqual(['All executions', '600', '1,210', '60', '30']);
  });

  it('has one column for each operation that the backend plans, also for unknown ones', () => {
    const [head, first] = rows(
      plan({ look: 10, book: 40, refund: 30, move: 20 }, { look: 1, book: 2, refund: 3, move: 4 }),
    );
    expect(head.slice(6)).toEqual(['Look', 'Book', 'Refund', 'Move']);
    expect(first.slice(4)).toEqual(['10/40/30/20', '300', '1', '2', '3', '4']);
  });
});
