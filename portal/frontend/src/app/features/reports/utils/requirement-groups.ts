import { Check, ExecutionResult } from '~/shared/models/result.model';
import { signsInWords } from '~/shared/utils/signed';

/** The part of an execution where a group stands. */
export type ReportSection = 'FUNCTIONAL' | 'LOAD' | 'EVIDENCE';

interface Group {
  id: string;
  section: ReportSection;
  title: string;
  /** The checks of the worker that belong to it. Every known check is in exactly one group. */
  checks: string[];
  /** What the project asks for here and no check covers. Always shown, so that a pass claims no more than it proves. */
  gap?: string;
}

const GROUPS: Group[] = [
  {
    id: 'double-booking',
    section: 'FUNCTIONAL',
    title: 'No duplicate parking reservations',
    checks: ['reservation.unique-space', 'reservation.race-total'],
  },
  {
    id: 'one-per-vehicle',
    section: 'FUNCTIONAL',
    title: 'One reservation per user and vehicle',
    checks: ['reservation.unique-user'],
  },
  {
    id: 'reservations',
    section: 'FUNCTIONAL',
    title: 'Correct reservations and refusals',
    checks: [
      'reservation.confirmed-stored',
      'reservation.explained',
      'reservation.details',
      'reservation.true-rejections',
      'reservation.expected-rejections',
    ],
    gap: 'whether a reservation without enough money is refused. Every test user has enough.',
  },
  {
    id: 'payments',
    section: 'FUNCTIONAL',
    title: 'Payments and balances',
    checks: [
      'financial.price',
      'financial.one-charge',
      'financial.opening',
      'financial.balance',
      'financial.charged-total',
    ],
    gap: 'whether the money is taken at the moment of the reservation. The audit shows the balances after the load.',
  },
  {
    id: 'availability',
    section: 'FUNCTIONAL',
    title: 'Parking availability on the board',
    checks: ['reservation.board'],
    gap: 'whether the board shows the end of the licence plate.',
  },
  { id: 'deposits', section: 'FUNCTIONAL', title: 'Deposits', checks: ['financial.deposits'] },
  {
    id: 'arrival-order',
    section: 'FUNCTIONAL',
    title: 'First come, first served',
    checks: ['reservation.first-come-first-served'],
    gap: 'the order in which the application handles requests. It is decided inside the application and needs a review of its design.',
  },
  {
    id: 'load',
    section: 'LOAD',
    title: 'Delivery and handling of the load',
    checks: ['performance.load-delivered', 'performance.served', 'performance.keeps-pace'],
  },
  {
    id: 'records',
    section: 'EVIDENCE',
    title: 'Complete records of requests and stored data',
    checks: [
      'reconciliation.records',
      'reconciliation.audit-complete',
      'reconciliation.operations-match',
    ],
  },
  {
    id: 'settled',
    section: 'EVIDENCE',
    title: 'All work finished before the audit',
    checks: ['reconciliation.settled', 'reconciliation.pending'],
  },
  {
    id: 'undisturbed',
    section: 'EVIDENCE',
    title: 'No influence from outside the workload',
    checks: ['reservation.isolated', 'reconciliation.excluded-untouched'],
  },
];
/** A check of another version of the worker has no group here. It stays visible in a row of its own. */
const OTHERS = 'others';

/** From what decides to what says least, so that a row never looks better than one of its checks. */
const STATUS_ORDER: Check['status'][] = [
  'FAIL',
  'INCOMPLETE',
  'INVALID',
  'REPORTED',
  'NOT_VERIFIED',
  'PASS',
  'NOT_APPLICABLE',
];
const STATUS_WORDS: Record<Check['status'], string> = {
  PASS: 'passed',
  FAIL: 'failed',
  INCOMPLETE: 'incomplete',
  INVALID: 'to review',
  NOT_VERIFIED: 'not verified',
  REPORTED: 'reported, not judged',
  NOT_APPLICABLE: 'not applicable',
};
/** A reader must see these without opening anything. */
const FINDINGS: Check['status'][] = ['FAIL', 'INCOMPLETE', 'INVALID'];

export interface RequirementRow {
  id: string;
  title: string;
  status: Check['status'];
  /** "1 failed · 4 passed" */
  counts: string;
  gap: string | null;
  checks: Check[];
  /** Whether something in it needs a look, so that it starts open. */
  open: boolean;
}

export interface RequirementRows {
  rows: RequirementRow[];
  /** Groups whose checks all lie outside this workload. They were not tested, so they are no row with a result. */
  notTested: string[];
}

/** The rows of one section. The status of a row only presents its checks: the verdict is the worker's. */
export function requirementRows(checks: Check[], section: ReportSection): RequirementRows {
  const own = checks.filter((check) => sectionOf(check) === section);
  const rows = GROUPS.filter((group) => group.section === section).map((group) =>
    row(
      group,
      own.filter((check) => group.checks.includes(check.id)),
    ),
  );
  const others = own.filter((check) => groupOf(check) === undefined);
  if (others.length > 0) {
    rows.push(row({ id: OTHERS, title: 'Other checks' }, others));
  }
  return {
    rows: rows.filter(({ status }) => status !== 'NOT_APPLICABLE'),
    notTested: rows.filter(({ status }) => status === 'NOT_APPLICABLE').map(({ title }) => title),
  };
}

/** Findings first. */
export function inOrder(checks: Check[]): Check[] {
  return [...checks].sort(
    (a, b) => STATUS_ORDER.indexOf(a.status) - STATUS_ORDER.indexOf(b.status),
  );
}

/** "1 failed · 4 passed": not applicable is counted apart, never as passed. */
export function countsInWords(checks: Check[]): string {
  return STATUS_ORDER.map((status) => ({
    status,
    found: checks.filter((check) => check.status === status).length,
  }))
    .filter(({ found }) => found > 0)
    .map(({ status, found }) => `${found} ${STATUS_WORDS[status]}`)
    .join(' · ');
}

/** One reason in one execution, with every check that it stopped or broke. */
export interface Finding {
  status: Check['status'];
  workload: string;
  found: string;
  /** How many records are affected, or 0. */
  affected: number;
  /** One of them, or null where the reader may not see which. */
  example: string | null;
  checks: { id: string; description: string; row: string }[];
}

/**
 * Everything that failed, lacks evidence or needs a review, over all executions. Checks that one missing answer stopped
 * share a reason, so they are one finding.
 */
export function findingsOf(executions: ExecutionResult[]): Finding[] {
  const findings: Finding[] = [];
  for (const { workload, checks } of executions) {
    for (const check of checks.filter(({ status }) => FINDINGS.includes(status))) {
      const entry = {
        id: check.id,
        description: check.description,
        row: rowId(groupOf(check)?.id ?? OTHERS, sectionOf(check), workload.id),
      };
      const same = findings.find(
        (finding) =>
          finding.workload === workload.id &&
          finding.status === check.status &&
          finding.status !== 'FAIL' &&
          finding.found === signsInWords(check.actual),
      );
      if (same) {
        same.checks.push(entry);
      } else {
        findings.push({
          status: check.status,
          workload: workload.id,
          found: signsInWords(check.actual),
          affected: check.offenderCount,
          example: check.offenders.length > 0 ? signsInWords(check.offenders[0]) : null,
          checks: [entry],
        });
      }
    }
  }
  return findings.sort((a, b) => STATUS_ORDER.indexOf(a.status) - STATUS_ORDER.indexOf(b.status));
}

/** The HTML ID of a row, so that a finding can lead to it. */
export function rowId(group: string, section: ReportSection, workload: string): string {
  return `${section.toLowerCase()}-${group}-${workload}`;
}

function row(group: Pick<Group, 'id' | 'title' | 'gap'>, checks: Check[]): RequirementRow {
  const sorted = inOrder(checks);
  const status = sorted[0]?.status ?? 'NOT_VERIFIED';
  return {
    id: group.id,
    title: group.title,
    status,
    counts: checks.length > 0 ? countsInWords(checks) : 'this result has no check for it',
    gap: group.gap ?? null,
    checks: sorted,
    open: FINDINGS.includes(status),
  };
}

function groupOf(check: Check): Group | undefined {
  return GROUPS.find(({ checks }) => checks.includes(check.id));
}

function sectionOf(check: Check): ReportSection {
  const known = groupOf(check);
  if (known) {
    return known.section;
  }
  if (check.group === 'PERFORMANCE') {
    return 'LOAD';
  }
  return check.group === 'RESERVATION' || check.group === 'FINANCIAL' ? 'FUNCTIONAL' : 'EVIDENCE';
}
