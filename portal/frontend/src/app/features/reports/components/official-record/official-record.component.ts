import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { StatusIndicatorComponent } from '../../../../shared/components/status-indicator/status-indicator.component';
import {
  EVIDENCE_STATUSES,
  OFFICIAL_RECORDS,
  OfficialRecord,
  OfficialStatus,
} from '../../../../shared/models/monitoring.model';

const INDICATORS: Record<OfficialRecord, string> = {
  COMPLETE: 'OK',
  EVIDENCE_PENDING: 'WAITING',
  EVIDENCE_INCOMPLETE: 'PROBLEM',
  NOT_EXECUTED: 'PROBLEM',
  NOT_OFFICIAL: 'NOT_APPLICABLE',
  NOT_ASSESSED: 'NOT_APPLICABLE',
};

/**
 * Whether the run counts as a complete official benchmark, and how complete its infrastructure evidence is, beside the
 * verdict and apart from it (decision 108). The backend decides both; this only shows them.
 */
@Component({
  selector: 'kronos-official-record',
  imports: [DatePipe, StatusIndicatorComponent],
  templateUrl: './official-record.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OfficialRecordComponent {
  readonly official = input.required<OfficialStatus>();

  protected readonly indicator = computed(() => INDICATORS[this.official().record]);
  protected readonly label = computed(() => OFFICIAL_RECORDS[this.official().record]);
  protected readonly evidence = computed(() => EVIDENCE_STATUSES[this.official().evidence]);
}
