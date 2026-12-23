import { ComponentFixture, TestBed } from '@angular/core/testing';
import { OfficialStatus } from '../../../../shared/models/monitoring.model';
import { OfficialRecordComponent } from './official-record.component';

describe('OfficialRecordComponent', () => {
  let fixture: ComponentFixture<OfficialRecordComponent>;

  function show(official: OfficialStatus): string {
    fixture = TestBed.createComponent(OfficialRecordComponent);
    fixture.componentRef.setInput('official', official);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  }

  it('shows a complete official benchmark apart from the verdict', () => {
    const text = show({
      record: 'COMPLETE',
      evidence: 'COMPLETE',
      reasons: [],
      nextAttemptAt: null,
    });
    expect(text).toContain('Complete official benchmark');
    expect(text).toContain('Infrastructure evidence: complete');
    expect(text).toContain('never changes');
  });

  it('says why a run is not a complete official benchmark, and when Kronos asks again', () => {
    const text = show({
      record: 'EVIDENCE_PENDING',
      evidence: 'PENDING',
      reasons: ['Cloud Run service 1, sustained-1: CPU has no value for a full minute'],
      nextAttemptAt: '2026-12-20T16:00:00Z',
    });
    expect(text).toContain('Official, infrastructure evidence pending');
    expect(text).toContain('CPU has no value for a full minute');
    expect(text).toContain('Kronos asks Google again for what is missing at');
  });

  it('never calls a run complete that was not executed', () => {
    const text = show({
      record: 'NOT_EXECUTED',
      evidence: 'NOT_REQUIRED',
      reasons: ['The run was not started: MONITORING_NOT_READY'],
      nextAttemptAt: null,
    });
    expect(text).toContain('Not a complete official benchmark: not executed');
    expect(text).not.toContain('Complete official benchmark');
  });
});
