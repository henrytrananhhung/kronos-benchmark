import { OperationName } from '../../../shared/models/operations';
import { fieldName } from './answer-fields';
import { showValues } from './allowed-values';
import { isObject, JsonObject, JsonValue } from './json-document';

/** A business case that a response can mean, as the configuration writes it: "SUCCESS" or "REJECTED:SPACE_TAKEN". */
export interface ResponseCase {
  meaning: string;
  label: string;
  need: 'required' | 'recommended' | 'preset' | 'optional';
  explanation: string;
}

const TOO_MUCH_LOAD: ResponseCase = {
  meaning: 'CAPACITY_ERROR',
  label: 'Too much load',
  need: 'preset',
  explanation:
    'Your application asks Kronos to slow down, usually with 429 or 503. Counted as an overload, never as a wrong answer.',
};
const LATER: ResponseCase = {
  meaning: 'PENDING',
  label: 'Accepted, the result follows later',
  need: 'optional',
  explanation:
    'Your application queues the request and decides later. Kronos then needs the request ID to find the result in your audit.',
};

/** The cases of each API, in the order of the page: required first. Rare cases can be added. */
export const CASES: Record<OperationName, ResponseCase[]> = {
  reserve: [
    {
      meaning: 'SUCCESS',
      label: 'Reserved',
      need: 'required',
      explanation: 'The space is now reserved for this user.',
    },
    {
      meaning: 'REJECTED:SPACE_TAKEN',
      label: 'Space already taken',
      need: 'required',
      explanation: 'Another user has this space. In the race, most users get this response.',
    },
    {
      meaning: 'REJECTED:ALREADY_HAS_SPACE',
      label: 'User or vehicle already has a reservation',
      need: 'recommended',
      explanation:
        'Users try again under load. Without this case, such a response counts as a technical error.',
    },
    TOO_MUCH_LOAD,
    {
      meaning: 'REJECTED:INSUFFICIENT_BALANCE',
      label: 'Not enough money',
      need: 'optional',
      explanation: 'The account cannot pay for the reservation.',
    },
    {
      meaning: 'REJECTED:BOOKING_CLOSED',
      label: 'Booking is closed',
      need: 'optional',
      explanation: 'Reservations are not possible at this time.',
    },
    {
      meaning: 'REJECTED:OTHER',
      label: 'Refused for another reason',
      need: 'optional',
      explanation: 'A business refusal that none of the cases above describes.',
    },
    LATER,
  ],
  spaces: [
    {
      meaning: 'SUCCESS',
      label: 'Spaces returned',
      need: 'required',
      explanation: 'The response lists all parking spaces with their state.',
    },
    TOO_MUCH_LOAD,
  ],
  deposit: [
    {
      meaning: 'SUCCESS',
      label: 'Deposited',
      need: 'required',
      explanation: 'The money is added to the account.',
    },
    TOO_MUCH_LOAD,
    {
      meaning: 'REJECTED:OTHER',
      label: 'Refused',
      need: 'optional',
      explanation: 'A business refusal, for example an amount that is too large.',
    },
    LATER,
  ],
};

/** Whether the API accepts requests and finishes them later. */
export function acceptsForLater(rules: JsonValue[]): boolean {
  return caseIndex(rules, LATER.meaning) >= 0;
}

/**
 * The cases of an API with this setup. When it accepts requests for later, every final answer may come in the audit
 * instead, so none of them has to be described. The backend judges such a setup in the same way.
 */
export function casesOf(operation: OperationName, rules: JsonValue[]): ResponseCase[] {
  if (!acceptsForLater(rules)) {
    return CASES[operation];
  }
  return CASES[operation].map((kind) =>
    kind.need === 'required' || kind.need === 'recommended' ? { ...kind, need: 'optional' } : kind,
  );
}

/** Required cases that are not described yet. */
export function missingCases(operation: OperationName, rules: JsonValue[]): ResponseCase[] {
  return casesOf(operation, rules).filter(
    ({ need, meaning }) => need === 'required' && caseIndex(rules, meaning) < 0,
  );
}

/** What a successful response of an API means. */
export function successLabel(operation: OperationName): string {
  return CASES[operation].find(({ meaning }) => meaning === 'SUCCESS')!.label;
}

export const NEEDS: Record<ResponseCase['need'], string> = {
  required: 'Required',
  recommended: 'Recommended',
  preset: 'Usual setting',
  optional: 'Optional',
};

/** The case of a rule. */
export function meaningOf(rule: JsonValue): string {
  if (!isObject(rule)) {
    return '';
  }
  return [rule['as'], rule['reason']].filter((part) => typeof part === 'string').join(':');
}

/** The first rule of a case, which the page shows and changes. Further rules of the case stay as they are. */
export function caseIndex(rules: JsonValue[], meaning: string): number {
  return rules.findIndex((rule) => meaningOf(rule) === meaning);
}

/** The case of a meaning as a new rule. */
export function newRule(meaning: string, status: number[]): JsonObject {
  const [as, reason] = meaning.split(':');
  return reason ? { as, reason, status } : { as, status };
}

/**
 * Writes the status codes and field conditions of a case. The first rule that fits decides, so a new rule goes before
 * the first rule that would always catch it: "200 with result DENIED" before a plain "200". Otherwise it goes before
 * the rules for too much load, which never share a status code with a business case, as people usually write them.
 */
export function writeCase(
  rules: JsonValue[],
  meaning: string,
  status: number[],
  where: JsonObject,
): JsonValue[] {
  const index = caseIndex(rules, meaning);
  if (index >= 0) {
    const old = rules[index] as JsonObject;
    const { where: _, ...others } = old;
    const rule =
      Object.keys(where).length > 0 ? { ...others, status, where } : { ...others, status };
    return rules.map((candidate, at) => (at === index ? rule : candidate));
  }
  const rule: JsonObject = { ...newRule(meaning, status) };
  if (Object.keys(where).length > 0) {
    rule['where'] = where;
  }
  const catching = shadowedBy([...rules, rule], rules.length);
  const load = rule['as'] === 'CAPACITY_ERROR' ? -1 : rules.findIndex(isLoadRule);
  const position = catching >= 0 ? catching : load >= 0 ? load : rules.length;
  const copy = [...rules];
  copy.splice(position, 0, rule);
  return copy;
}

export function removeCase(rules: JsonValue[], meaning: string): JsonValue[] {
  const index = caseIndex(rules, meaning);
  return rules.filter((_, at) => at !== index);
}

/**
 * The earlier rule that always fits before the rule at this place, or -1. Then the rule can never decide: every status
 * of it is in the earlier rule, and every condition of the earlier rule is also one of this rule.
 */
export function shadowedBy(rules: JsonValue[], index: number): number {
  const rule = rules[index];
  if (!isObject(rule)) {
    return -1;
  }
  return rules
    .slice(0, index)
    .findIndex(
      (earlier) =>
        isObject(earlier) &&
        statuses(rule).every((status) => statuses(earlier).includes(status)) &&
        covers(earlier['where'], rule['where']) &&
        covers(earlier['whereHeader'], rule['whereHeader']),
    );
}

/** Moves a rule so that it comes directly before another one. */
export function moveBefore(rules: JsonValue[], index: number, before: number): JsonValue[] {
  const copy = [...rules];
  const [rule] = copy.splice(index, 1);
  copy.splice(before, 0, rule);
  return copy;
}

/** A rule in words, such as "200 · result is OK, why is OCCUPIED". */
export function describeRule(rule: JsonValue): string {
  if (!isObject(rule)) {
    return '';
  }
  const conditions = [
    ...Object.entries(isObject(rule['where']) ? rule['where'] : {}).map(
      ([pointer, allowed]) => `${fieldName(pointer)} is ${showValues(allowed)}`,
    ),
    ...Object.entries(isObject(rule['whereHeader']) ? rule['whereHeader'] : {}).map(
      ([name, allowed]) => `header ${name} is ${showValues(allowed)}`,
    ),
  ];
  return [statuses(rule).join(', '), conditions.join(', ')].filter(Boolean).join(' · ');
}

export function statuses(rule: JsonValue): number[] {
  const status = isObject(rule) ? rule['status'] : undefined;
  return Array.isArray(status)
    ? status.filter((code): code is number => typeof code === 'number')
    : [];
}

/** A rule for too much load with only 429 and 5xx codes, which no business case may use. */
function isLoadRule(rule: JsonValue): boolean {
  return (
    meaningOf(rule) === 'CAPACITY_ERROR' &&
    statuses(rule).every((status) => status === 429 || status >= 500)
  );
}

/** Whether every condition of the first group is also in the second, with no other allowed value. */
function covers(general: JsonValue | undefined, specific: JsonValue | undefined): boolean {
  const wide = isObject(general) ? general : {};
  const narrow = isObject(specific) ? specific : {};
  return Object.entries(wide).every(([place, allowed]) => {
    if (!(place in narrow)) {
      return false;
    }
    const wider = valuesOf(allowed);
    return valuesOf(narrow[place]).every((value) => wider.includes(value));
  });
}

function valuesOf(allowed: JsonValue | undefined): string[] {
  const values = Array.isArray(allowed) ? allowed : [allowed];
  return values.map((value) => JSON.stringify(value));
}
