import { AnswerField, fieldName } from './answer-fields';
import { isObject, JsonValue, pathOf, toPointer } from './json-document';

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
  return plain(pathOf(pointer).at(-1) ?? '');
}

function plain(name: string): string {
  return name.toLowerCase().replace(/[^a-z0-9]/g, '');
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

/** Names of fields that hold a secret themselves, without case and separators: "access_key" is "accesskey". */
const SECRET_NAME =
  /password|passwd|passphrase|secret|token|apikey|(access|private|client|signing|session|master|encryption)key|credential|authorization|cookie|^auth($|key|value|code|header)/;
/** Names of groups whose fields are all treated as secrets, such as "auth" in { "auth": { "value": … } }. */
const SECRET_GROUP = /^(auth|authentication|authorization|credentials?|secrets?|apikeys?|tokens?)$/;

/** Whether a field probably holds a secret. Fixed values are saved and exported, so people are asked first. */
export function looksSecret(pointer: string): boolean {
  const names = pathOf(pointer).map(plain);
  return (
    SECRET_NAME.test(names.at(-1) ?? '') ||
    names.slice(0, -1).some((name) => SECRET_GROUP.test(name))
  );
}

/** Whether the value of a field is hidden on the screen and never kept beyond the tab: secrets and logins. */
export function hidesValue(pointer: string): boolean {
  return looksSecret(pointer) || RULES.login.name.test(plainName(pointer));
}

/**
 * Whether a text, once its placeholders are removed, still contains literal text that could be a secret. Only spaces,
 * separators and the usual words of an Authorization header are harmless: "Bearer {{user.token}}" is not a secret, but
 * "{{batch.id}}:my-password" is.
 */
export function hasLiteralText(text: string): boolean {
  const rest = text.replace(/\{\{\s*[^{}\s]+\s*}}/g, ' ');
  return !/^[\s\-_:;,./|]*((bearer|basic|token)\b)?[\s\-_:;,./|]*$/i.test(rest);
}

/** The same fields for a list on the screen. Values that look like logins are not repeated. */
export function withoutSecrets(fields: AnswerField[], logins: string[] = []): AnswerField[] {
  return fields.map((field) =>
    logins.includes(field.pointer) || hidesValue(field.pointer)
      ? { ...field, value: '•••' }
      : field,
  );
}

/** The parts of a JSON text: texts, numbers, true, false, null and the punctuation. Everything between is space. */
const TOKEN = /"(?:[^"\\]|\\.)*"|-?\d[\d.eE+-]*|true|false|null|[{}[\]:,]/g;

/** Where the scanner is: in an object, with the name of the current member, or in a list, at a position. */
type Frame =
  { list: false; name: string | null; expectsName: boolean } | { list: true; index: number };

/**
 * A JSON text for the screen, with the values of secrets and logins replaced. The names of the enclosing groups count
 * too, so { "auth": { "value": … } } is hidden. Everything else stays exactly as it is, so no number is rounded and the
 * layout of the text is kept.
 */
export function maskedJson(text: string): string {
  const frames: Frame[] = [];
  return text.replace(TOKEN, (token: string) => {
    const top = frames.at(-1);
    switch (token) {
      case '{':
        frames.push({ list: false, name: null, expectsName: true });
        return token;
      case '[':
        frames.push({ list: true, index: 0 });
        return token;
      case '}':
      case ']':
        frames.pop();
        return token;
      case ',':
        if (top?.list) {
          top.index++;
        } else if (top) {
          top.expectsName = true;
        }
        return token;
      case ':':
        if (top && !top.list) {
          top.expectsName = false;
        }
        return token;
    }
    if (top && !top.list && top.expectsName) {
      top.name = readName(token);
      return token;
    }
    const path = frames.map((frame) => (frame.list ? String(frame.index) : (frame.name ?? '')));
    return frames.length > 0 && hidesValue(toPointer(path)) ? '"•••"' : token;
  });
}

function readName(token: string): string {
  try {
    return String(JSON.parse(token));
  } catch {
    return '';
  }
}

/** An address for the screen, with the values of URL parameters that look like secrets replaced. */
export function maskedUrl(url: string): string {
  return url.replace(/([?&])([^=&#]+)=([^&#]*)/g, (parameter, separator: string, name: string) =>
    hidesValue('/' + safeDecode(name)) ? `${separator}${name}=•••` : parameter,
  );
}

function safeDecode(text: string): string {
  try {
    return decodeURIComponent(text);
  } catch {
    return text;
  }
}
