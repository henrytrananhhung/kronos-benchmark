import { AnswerField, fieldName } from './answer-fields';
import { isObject, JsonValue, pathOf } from './json-document';

/** A value that Kronos offers. It is used only after somebody has confirmed it. */
export interface Suggestion<T = string> {
  value: T;
  /** Why this one, in words. */
  reason: string;
}

/** The required values of a seed answer that may be suggested. */
export type SeedValue =
  | 'users'
  | 'spaces'
  | 'userId'
  | 'initialBalance'
  | 'login'
  | 'spaceId'
  | 'number'
  | 'open'
  | 'date'
  | 'price'
  | 'credentialsExpireAt';

const isNumber = (value: JsonValue) => typeof value === 'number';
const isDate = (value: JsonValue) => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value);
const isTime = (value: JsonValue) =>
  typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(value);
const isListOfObjects = (value: JsonValue) => Array.isArray(value) && isObject(value[0]);

/**
 * How a value can be recognised: by its type, when no other field has this type, or by its usual name. Money units and
 * the meaning of answers are never guessed, so they are not here.
 */
const RULES: Record<
  SeedValue,
  { fits: (value: JsonValue) => boolean; only?: string; name: RegExp }
> = {
  users: { fits: isListOfObjects, name: /user|account|customer|member|driver/ },
  spaces: { fits: isListOfObjects, name: /space|slot|lot|spot|bay/ },
  userId: { fits: () => true, name: /^(user|account|customer|member)?id$/ },
  initialBalance: { fits: isNumber, name: /balance/ },
  login: { fits: (value) => typeof value === 'string', name: /token|jwt|session/ },
  spaceId: { fits: () => true, name: /^(space|slot|lot|spot|bay)?id$/ },
  number: { fits: isNumber, name: /^(space|slot|lot|spot|bay)?(number|no|nr|num)$/ },
  open: { fits: (value) => typeof value === 'boolean', only: 'yes/no value', name: /open/ },
  date: { fits: isDate, only: 'date', name: /date|day/ },
  price: { fits: isNumber, only: 'number', name: /price|fee|cost|rate/ },
  credentialsExpireAt: { fits: isTime, only: 'point in time', name: /expire|valid/ },
};

/** The only field that fits, or null. Two possible fields are a question for people, never a ranking. */
export function suggestField(value: SeedValue, fields: AnswerField[]): Suggestion | null {
  const rule = RULES[value];
  const fitting = fields.filter((field) => rule.fits(field.value));
  if (fitting.length === 1 && rule.only) {
    return { value: fitting[0].pointer, reason: `the only ${rule.only} outside the lists` };
  }
  const named = fitting.filter((field) => rule.name.test(plainName(field.pointer)));
  return named.length === 1
    ? { value: named[0].pointer, reason: `because of its name “${fieldName(named[0].pointer)}”` }
    : null;
}

/** The last part of a place without case and separators: "/window/Booking_Day" is "bookingday". */
function plainName(pointer: string): string {
  return (pathOf(pointer).at(-1) ?? '').toLowerCase().replace(/[^a-z0-9]/g, '');
}

/** Usual names of the values that Kronos sends to a Seed API. Amounts are missing on purpose. */
const REQUEST_RULES: { variable: string; fits: (value: JsonValue) => boolean; name: RegExp }[] = [
  { variable: 'batch.id', fits: (value) => typeof value === 'string', name: /^(test)?batch(id)?$/ },
  {
    variable: 'batch.runId',
    fits: (value) => typeof value === 'string',
    name: /^(test)?run(id)?$/,
  },
  { variable: 'seed.offset', fits: isNumber, name: /^(offset|skip|from|start)$/ },
  { variable: 'seed.count', fits: isNumber, name: /^(count|limit|size|pagesize|take)$/ },
  { variable: 'seed.totalUsers', fits: isNumber, name: /^(total|of|totalusers|usercount|users)$/ },
  { variable: 'seed.requiredSpaces', fits: isNumber, name: /(spaces|slots|lots|spots|bays)$/ },
  { variable: 'seed.credentialsValidUntil', fits: isTime, name: /./ },
  {
    variable: 'money.currency',
    fits: (value) => typeof value === 'string' && /^[A-Z]{3}$/.test(value),
    name: /currency/,
  },
];

/** A Kronos value for each pasted field of a seed request, where exactly one field and one value fit together. */
export function suggestForSeedRequest(fields: AnswerField[]): Map<string, Suggestion> {
  const pairs = fields.flatMap((field) => {
    const fitting = REQUEST_RULES.filter(
      (rule) => rule.fits(field.value) && rule.name.test(plainName(field.pointer)),
    );
    return fitting.length === 1 ? [{ field, variable: fitting[0].variable }] : [];
  });
  return new Map(
    pairs
      .filter(({ variable }) => pairs.filter((pair) => pair.variable === variable).length === 1)
      .map(({ field, variable }) => [
        field.pointer,
        {
          value: variable,
          reason: isTime(field.value)
            ? 'the only point in time in this request'
            : `because of its name “${plainName(field.pointer) && fieldName(field.pointer)}”`,
        },
      ]),
  );
}

/** Whether a field probably holds a secret. Fixed values are saved and exported, so people are asked first. */
export function looksSecret(pointer: string): boolean {
  return /password|passwd|secret|token|apikey|credential|authorization/.test(plainName(pointer));
}

/** Whether the value of a field is hidden on the screen and never kept beyond the tab: secrets and logins. */
export function hidesValue(pointer: string): boolean {
  return looksSecret(pointer) || RULES.login.name.test(plainName(pointer));
}

/** The same fields for a list on the screen. Values that look like logins are not repeated. */
export function withoutSecrets(fields: AnswerField[], logins: string[] = []): AnswerField[] {
  return fields.map((field) =>
    logins.includes(field.pointer) || hidesValue(field.pointer)
      ? { ...field, value: '•••' }
      : field,
  );
}

/** A field name in quotes, the colon, and a single value: text, number, true, false or null. */
const MEMBER = /("(?:[^"\\]|\\.)*")(\s*:\s*)("(?:[^"\\]|\\.)*"|-?\d[\d.eE+-]*|true|false|null)/g;

/**
 * A JSON text for the screen, with the values of secrets and logins replaced. Everything else stays exactly as it is,
 * so no number is rounded and the layout of the text is kept.
 */
export function maskedJson(text: string): string {
  return text.replace(MEMBER, (member: string, key: string, colon: string) => {
    let name: string;
    try {
      name = JSON.parse(key) as string;
    } catch {
      return member;
    }
    return hidesValue('/' + name) ? `${key}${colon}"•••"` : member;
  });
}
