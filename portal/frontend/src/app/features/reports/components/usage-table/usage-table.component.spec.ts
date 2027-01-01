import { TestBed } from '@angular/core/testing';
import { UsageRow, UsageTableComponent } from './usage-table.component';

const CPU: UsageRow = {
  id: 'cpu',
  label: 'CPU utilization',
  average: '39.5%',
  highest: '47.0%',
  p99: '58.0%',
  configured: '2 vCPU per instance',
};

describe('UsageTableComponent', () => {
  function show(rows: UsageRow[]): string[][] {
    const fixture = TestBed.createComponent(UsageTableComponent);
    fixture.componentRef.setInput('caption', 'Cloud Run service 1');
    fixture.componentRef.setInput('rows', rows);
    fixture.detectChanges();
    return [...(fixture.nativeElement as HTMLElement).querySelectorAll('tr')].map((row) =>
      [...row.children].map((cell) => cell.textContent.replace(/\s+/g, ' ').trim()),
    );
  }

  it('puts average, highest sample, percentile and the configured value of a metric into one row', () => {
    const [head, row] = show([CPU]);

    expect(head).toEqual([
      'Metric',
      'Avg (full minutes)',
      'Max 1-min sample',
      'p99 (est.), max 1-min',
      'Configured',
    ]);
    expect(row).toEqual(['CPU utilization', '39.5%', '47.0%', '58.0%', '2 vCPU per instance']);
  });

  it('tells a real zero, a value that does not exist and a missing one apart', () => {
    const rows = show([
      CPU,
      { id: 'a', label: 'Commands', average: '0', highest: '0', p99: null, configured: null },
      {
        ...CPU,
        id: 'b',
        label: 'Connections',
        missing: 'Kronos has no permission to read it',
        configured: '300',
      },
    ]);

    expect(rows[2]).toEqual(['Commands', '0', '0', 'n/a', 'n/a']);
    expect(rows[3]).toEqual(['Connections', 'No data. Kronos has no permission to read it', '300']);
  });

  it('has no column for percentiles where no value has one', () => {
    const [head, row] = show([{ ...CPU, p99: null }]);

    expect(head).toHaveLength(4);
    expect(row).toEqual(['CPU utilization', '39.5%', '47.0%', '2 vCPU per instance']);
  });
});
