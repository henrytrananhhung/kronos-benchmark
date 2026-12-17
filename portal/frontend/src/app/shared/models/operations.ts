/**
 * The business operations of the parking benchmark and how the pages present them, in one place. Ask for a property,
 * such as hasBoard, instead of comparing names. Presentation only: what is valid and what passes, Java decides.
 */
export type OperationName = 'reserve' | 'spaces' | 'deposit';

export interface Operation {
  name: OperationName;
  /** What a user does, in the setup. */
  label: string;
  /** Many of them, in workloads and reports. */
  plural: string;
  /** The same in the form and in the reports. */
  colour: string;
  /** Why the benchmark uses it, in the list of the APIs. */
  purpose: string;
  /** What Kronos does with it, at the top of its page. */
  explanation: string;
  /** Placeholders of the fields for pasting a request. */
  example: { line: string; body: string };
  /** What it stores in the application, with an ID that Kronos can match. Null for an operation that only reads. */
  record: { noun: string; idHeading: string } | null;
  /** Whether its response lists all spaces, which Kronos compares with the audit. */
  hasBoard: boolean;
  /** Whether its request can use values of one space. */
  usesSpace: boolean;
  /** Whether its request has an amount of money. */
  usesAmount: boolean;
}

/** In the order of the pages. */
export const OPERATIONS: readonly Operation[] = [
  {
    name: 'reserve',
    label: 'Reserve a space',
    plural: 'Reservations',
    colour: '#257de0',
    purpose: 'A user reserves one parking space. It is part of every official benchmark.',
    explanation:
      'A test user reserves one parking space and pays the price. Vehicle ID and space ID come from your Seed response.',
    example: {
      line: 'PUT http://localhost:9000/v2/lots/12/claim',
      body: 'For example:\n{ "car": { "id": 2001 }, "day": "2026-12-17" }',
    },
    record: { noun: 'reservation', idHeading: 'Reservation ID' },
    hasBoard: false,
    usesSpace: true,
    usesAmount: false,
  },
  {
    name: 'spaces',
    label: 'View the spaces',
    plural: 'Reading spaces',
    colour: '#f47230',
    purpose:
      'A user looks at all parking spaces. Kronos also reads them before and after each test.',
    explanation:
      'A test user looks at all parking spaces. Kronos also calls this API before the test, when all spaces must be free, and after it, to compare the spaces with your Audit.',
    example: {
      line: 'GET http://localhost:9000/v2/lots?day=2026-12-17',
      body: 'A GET request has no body. Leave this empty.',
    },
    record: null,
    hasBoard: true,
    usesSpace: false,
    usesAmount: false,
  },
  {
    name: 'deposit',
    label: 'Deposit money',
    plural: 'Deposits',
    colour: '#00b894',
    purpose: 'A user adds money to the account.',
    explanation: 'A test user adds money to the account. Kronos chooses the amount.',
    example: {
      line: 'POST http://localhost:9000/v2/balance/top-ups',
      body: 'For example:\n{ "requestId": "6f1c2c1e-0a53-4c7e-9d0b-6a1f5f0e7b11", "cents": 2000 }',
    },
    record: { noun: 'deposit', idHeading: 'Deposit ID' },
    hasBoard: false,
    usesSpace: false,
    usesAmount: true,
  },
];

export function operationOf(name: OperationName): Operation {
  return OPERATIONS.find((operation) => operation.name === name)!;
}

/**
 * The reasons of a business refusal. The setup names its cases for each API in other words, see response-cases.ts,
 * because there they answer what the application means.
 */
export const REFUSAL_REASONS: readonly { reason: string; rule: string; report: string }[] = [
  { reason: 'SPACE_TAKEN', rule: 'Refused: the space is taken', report: 'space taken' },
  {
    reason: 'ALREADY_HAS_SPACE',
    rule: 'Refused: already has a space',
    report: 'already has a space',
  },
  {
    reason: 'INSUFFICIENT_BALANCE',
    rule: 'Refused: not enough money',
    report: 'not enough money',
  },
  { reason: 'BOOKING_CLOSED', rule: 'Refused: booking is closed', report: 'booking closed' },
  { reason: 'OTHER', rule: 'Refused: another reason', report: 'other reason' },
];
