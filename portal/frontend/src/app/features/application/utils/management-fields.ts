import { FieldDescription, Need } from '../models/field-description.model';

const TEXT = 'text';
const ID = 'text or whole number';
const WHOLE = 'whole number';
const TIME = 'time (ISO 8601)';
const DATE = 'date (YYYY-MM-DD)';

function field(name: string, type: string, need: Need, meaning: string): FieldDescription {
  return { name, type, need, meaning };
}

/**
 * The messages of Seed, Audit and Cleanup in words. Names and needs follow
 * contract/schemas/management-api.schema.json; a test compares them.
 */
export const SEED_REQUEST: FieldDescription[] = [
  field('runId', TEXT, 'Information', 'The name of the benchmark run. Useful in your logs.'),
  field(
    'batchId',
    TEXT,
    'Required',
    'The name of this test data. Store it with everything you create: Audit and Cleanup ask for the same batchId. A run can have several batches, one after the other.',
  ),
  field(
    'offset',
    WHOLE,
    'Required',
    'How many users of this batch Kronos already has. 0 in the first call.',
  ),
  field(
    'count',
    WHOLE,
    'Required',
    'How many users to return in this call. Return exactly this number. At most 250.',
  ),
  field(
    'totalUsers',
    WHOLE,
    'Information',
    'How many users the batch will have after all calls. Do not create all of them in one call.',
  ),
  field(
    'initialBalance',
    'number',
    'Required',
    'The money in the account of each new user, in the money format of your setup: 100 or 10000 for USD 100.',
  ),
  field('currency', TEXT, 'Information', 'Three letters, such as USD.'),
  field(
    'requiredSpaces',
    WHOLE,
    'Required',
    'How many free parking spaces the test needs: always 80.',
  ),
  field(
    'credentialsValidUntil',
    TIME,
    'Conditional',
    'The logins of the test users must work at least until this time. Ignore it when your business APIs need no login.',
  ),
];

export const SEED_RESPONSE: FieldDescription[] = [
  field('batchId', TEXT, 'Required', 'The batchId of the request.'),
  field(
    'credentialsExpireAt',
    TIME,
    'Conditional',
    'When the logins stop working. Not earlier than credentialsValidUntil. Required when your business APIs need a login.',
  ),
  field(
    'booking.open',
    'true or false',
    'Required',
    'Must be true: the test users can reserve now, at any time of day.',
  ),
  field(
    'booking.date',
    DATE,
    'Required',
    'The day for which the test users reserve. Your application chooses it.',
  ),
  field(
    'booking.price',
    'number',
    'Required',
    'The price of one reservation, in the money format of your setup. Official benchmarks need USD 10.',
  ),
  field(
    'spaces',
    'list',
    'Required',
    'All 80 parking spaces, the same list in every call. All are free on the booking date.',
  ),
  field(
    'spaces[].spaceId',
    ID,
    'Required',
    'Your own ID of the space. Kronos sends it when a user reserves.',
  ),
  field(
    'spaces[].number',
    WHOLE,
    'Required',
    'The number of the space: 1 to 80, each exactly once. It may differ from your ID.',
  ),
  field(
    'spaces[].data',
    'object',
    'Optional',
    'Further fields of the space that your reservation API needs, such as a zone.',
  ),
  field('users', 'list', 'Required', 'The users of this call: exactly as many as count.'),
  field(
    'users[].userId',
    ID,
    'Required',
    'Your own ID of the user, different for every user of the batch.',
  ),
  field(
    'users[].headers',
    'object of texts',
    'Conditional',
    'The complete login headers of this user, different for every user. Kronos sends them unchanged with each business request. Required when your business APIs need a login.',
  ),
  field(
    'users[].data',
    'object',
    'Required',
    'What your business APIs need to know about the user. Add any field, such as vehicleId.',
  ),
  field(
    'users[].data.initialBalance',
    'number',
    'Required',
    'The money that is really in the account now. At least the price of one reservation.',
  ),
];

export const AUDIT_REQUEST: FieldDescription[] = [
  field('runId', TEXT, 'Information', 'The name of the benchmark run.'),
  field('batchId', TEXT, 'Required', 'Report only about this batch.'),
  field(
    'section',
    TEXT,
    'Required',
    'What to report: status, reservations, charges, accounts or operations.',
  ),
  field(
    'cursor',
    'text or null',
    'Conditional',
    'null for the first page. After that, the nextCursor of your last response.',
  ),
  field(
    'limit',
    WHOLE,
    'Required',
    'The most records in one response. Kronos sends 1000. You may return fewer and continue with nextCursor.',
  ),
];

const PAGE: FieldDescription[] = [
  field('batchId', TEXT, 'Required', 'The batchId of the request.'),
  field('section', TEXT, 'Required', 'The section of the request.'),
  field(
    'nextCursor',
    'text or null',
    'Required',
    'null on the last page. Otherwise any text that tells your application where to continue. Never the same text twice.',
  ),
  field(
    'items',
    'list',
    'Required',
    'The records of this page. An empty list when there are none.',
  ),
];

/** The response of each section of the audit. */
export const AUDIT_RESPONSES: Record<string, FieldDescription[]> = {
  status: [
    field('batchId', TEXT, 'Required', 'The batchId of the request.'),
    field('section', TEXT, 'Required', 'Always “status”.'),
    field(
      'settled',
      'true or false',
      'Required',
      'true is a promise: no work of this batch is waiting or running, so the facts no longer change. While it is false, Kronos asks again every second, for at most 120 seconds.',
    ),
    field('outstanding', WHOLE, 'Required', 'How many operations are still waiting or running.'),
    field('snapshotAt', TIME, 'Required', 'When these facts were read.'),
    field('serverTime', TIME, 'Required', 'What the clock of your application shows now.'),
    field(
      'source',
      TEXT,
      'Optional',
      'Where the facts come from, such as postgresql. Never a cache.',
    ),
    field(
      'targetDate',
      'date or null',
      'Required',
      'The booking date of the batch. null for an unknown or cleaned batch.',
    ),
    field(
      'priceMinor',
      'whole number or null',
      'Required',
      'The price of one reservation in cents: 1000 for USD 10. null for an unknown or cleaned batch.',
    ),
    field(
      'currency',
      'text or null',
      'Required',
      'Such as USD. null for an unknown or cleaned batch.',
    ),
    field(
      'totals.reservations',
      WHOLE,
      'Required',
      'How many records the section “reservations” lists in all its pages. The next three numbers work in the same way.',
    ),
    field('totals.charges', WHOLE, 'Required', 'Number of records in “charges”.'),
    field('totals.accounts', WHOLE, 'Required', 'Number of records in “accounts”.'),
    field('totals.operations', WHOLE, 'Required', 'Number of records in “operations”.'),
    field(
      'otherReservationsOnTargetDate',
      WHOLE,
      'Required',
      'Reservations on this day that do not belong to the batch. Normally 0.',
    ),
    field(
      'evidence.charges',
      TEXT,
      'Required',
      'TRANSACTIONS: you store one record for each charge. AGGREGATE: only a sum for each account. UNAVAILABLE: neither.',
    ),
    field(
      'evidence.balances',
      TEXT,
      'Required',
      'AVAILABLE or UNAVAILABLE: whether “accounts” has the five amounts.',
    ),
  ],
  reservations: [
    ...PAGE,
    field('items[].reservationId', ID, 'Required', 'Your ID of the stored reservation.'),
    field('items[].userId', ID, 'Required', 'The user from Seed who has the reservation.'),
    field(
      'items[].vehicleRef',
      ID,
      'Required',
      'Your ID of the vehicle, the same as in the section “accounts”.',
    ),
    field('items[].spaceId', ID, 'Required', 'The space ID from Seed.'),
    field('items[].date', DATE, 'Required', 'The day of the reservation.'),
    field(
      'items[].correlationId',
      'text or null',
      'Optional',
      'The ID that connects this record with one request, when your application stores one.',
    ),
  ],
  charges: [
    ...PAGE,
    field('items[].chargeId', ID, 'Required', 'Your ID of the stored charge.'),
    field('items[].userId', ID, 'Required', 'The user who paid.'),
    field(
      'items[].reservationId',
      'text, whole number or null',
      'Required',
      'The reservation that was paid. null when the charge belongs to none.',
    ),
    field('items[].amountMinor', WHOLE, 'Required', 'The amount in cents: 1000 means USD 10.00.'),
  ],
  accounts: [
    ...PAGE,
    field(
      'items[].userId',
      ID,
      'Required',
      'One record for every user of the batch, also without a reservation.',
    ),
    field('items[].vehicleRef', ID, 'Required', 'Your ID of the vehicle of this user.'),
    field(
      'items[].openingMinor',
      WHOLE,
      'Conditional',
      'The balance that Seed created, in cents. This and the next four amounts are required when evidence.balances is AVAILABLE.',
    ),
    field(
      'items[].depositCount',
      WHOLE,
      'Conditional',
      'How many deposits were stored since then. The opening balance is not a deposit.',
    ),
    field('items[].depositMinor', WHOLE, 'Conditional', 'The sum of these deposits, in cents.'),
    field('items[].chargedMinor', WHOLE, 'Conditional', 'The sum of the charges, in cents.'),
    field(
      'items[].closingMinor',
      WHOLE,
      'Conditional',
      'The balance that is stored now, in cents. Read it from the database, do not calculate it from the other numbers.',
    ),
  ],
  operations: [
    ...PAGE,
    field(
      'items[].correlationId',
      TEXT,
      'Required',
      'The ID that your application returned, or that Kronos sent, when the request was accepted.',
    ),
    field('items[].type', TEXT, 'Required', 'RESERVE or DEPOSIT.'),
    field('items[].userId', ID, 'Required', 'The user who sent the request.'),
    field(
      'items[].spaceId',
      ID,
      'Optional',
      'For a reservation: the space. Leave it out when there is none, as for a deposit: null is refused.',
    ),
    field(
      'items[].amountMinor',
      WHOLE,
      'Optional',
      'For a deposit: the amount in cents. Leave it out when there is none, as for a reservation: null is refused.',
    ),
    field(
      'items[].outcome',
      TEXT,
      'Required',
      'SUCCESS, REJECTED (refused for a business reason) or FAILED (a technical error).',
    ),
    field(
      'items[].reason',
      'text or null',
      'Optional',
      'For REJECTED: one of the reasons of the response rules, such as SPACE_TAKEN. Anything else, or nothing, counts as OTHER: a refusal that should not occur and that fails a check.',
    ),
    field(
      'items[].reservationId',
      'text, whole number or null',
      'Optional',
      'For a successful reservation: its ID.',
    ),
    field(
      'items[].completedAt',
      TIME,
      'Required',
      'When the result was stored, not when the message arrived.',
    ),
  ],
};

export const CLEANUP_REQUEST: FieldDescription[] = [
  field('runId', TEXT, 'Information', 'The name of the benchmark run.'),
  field('batchId', TEXT, 'Required', 'Remove only this batch.'),
];

export const CLEANUP_RESPONSE: FieldDescription[] = [
  field('batchId', TEXT, 'Required', 'The batchId of the request.'),
  field(
    'status',
    TEXT,
    'Required',
    'CLEAN: nothing of this batch is left, and nothing of it can change anything again. IN_PROGRESS: your application is still working, and Kronos asks again.',
  ),
  field('remaining.users', WHOLE, 'Required', 'Users that still exist. 0 with CLEAN.'),
  field(
    'remaining.reservations',
    WHOLE,
    'Required',
    'Reservations that still exist. 0 with CLEAN.',
  ),
  field(
    'remaining.pendingOperations',
    WHOLE,
    'Required',
    'Work that is still waiting or running. 0 with CLEAN.',
  ),
  field('deleted', 'object of whole numbers', 'Optional', 'What you removed. Only information.'),
];
