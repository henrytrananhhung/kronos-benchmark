/** How far the portal trusts what the monitor last read from the IAP policy. */
export type Freshness = 'FRESH' | 'STALE' | 'OLD' | 'MISSING';

export type OutcomeKind =
  | 'ADDED'
  | 'ALREADY_PRESENT'
  | 'REMOVED'
  | 'NOT_PRESENT'
  | 'IS_ADMIN'
  | 'OUTSIDE_KRONOS'
  | 'DOMAIN_NOT_ALLOWED'
  | 'REFUSED';

export type Refusal =
  'EXPIRED' | 'NOT_ADMIN' | 'CHANGES_DISABLED' | 'PARTICIPANTS_IN_ACCESS_FILE' | 'INVALID';

export interface AccessChangeRequest {
  id: string;
  actor: string;
  requestedAt: string;
  add: string[];
  remove: string[];
}

export interface AccessChangeResult {
  id: string;
  finishedAt: string;
  refusal?: Refusal;
  outcomes: { email: string; kind: OutcomeKind; reason?: string }[];
}

export interface PolicyState {
  readAt: string;
  freshness: Freshness;
  monitorSeenAt?: string;
  changesEnabled: boolean;
  domains: string[];
  outside: string[];
  otherRoles: string[];
  changedOutsideAt?: string;
}

export interface Participant {
  email: string;
  status: 'GRANTED' | 'ADDING' | 'REMOVING';
  /** Set within ten minutes of being added: IAP may still refuse the person for a few minutes. */
  addedAt?: string;
}

/** The access page, as the backend describes it. */
export interface AdminAccess {
  mode: 'LOCAL' | 'IAP';
  /** ACCESS_FILE: until the switch, the list of older versions in access.json, which nobody changes here. */
  source?: 'IAP_POLICY' | 'ACCESS_FILE';
  admins: string[];
  policy?: PolicyState;
  participants: Participant[];
  pending: AccessChangeRequest[];
  recent: AccessChangeResult[];
  mayChange: boolean;
  whyNot?: string;
}

export interface AccessChange {
  id: string;
  request?: AccessChangeRequest;
  result?: AccessChangeResult;
}

/** What the VM says when an administrator stops Kronos. */
export interface StopAnswer {
  stopping: boolean;
  /** Why it does not, in whole sentences. */
  reasons: string[];
}

export interface AuditLine {
  at: string;
  source: 'PORTAL' | 'MONITOR';
  actor?: string;
  action: string;
  applicationId?: string;
  subject?: string;
  detail?: string;
}
