import { PreviewVariable } from '../models/preview.model';
import { JsonObject, JsonValue } from './json-document';
import { valueLabel } from './kronos-values';
import { applyDecisions, NOT_KEPT, readRequest, valuesIn } from './pasted-request';
import { Suggestion } from './suggestions';

/** The methods that the configuration allows. */
export const METHODS = ['GET', 'POST', 'PUT', 'PATCH'];

/** One value of a pasted request that needs a decision: a part of the path, a URL parameter or a field of the body. */
export interface RequestValue {
  /** "path:3" for the fourth part of the path, "?day" for a URL parameter, a JSON Pointer for the body. */
  place: string;
  /** How the value is shown, such as "/v2/lots/{12}/claim", "day" or "car.id". */
  name: string;
  kind: 'path' | 'query' | 'body';
  value: JsonValue;
}

/** A pasted request of a business API: the request line and the body. */
export interface ReadApiRequest {
  method: string | null;
  /** The address without the base URL, starting with "/". */
  path: string;
  /** Scheme, host and port of a pasted absolute address that differ from the base URL, or null. */
  otherAddress: string | null;
  query: [string, string][];
  body: JsonObject | null;
  values: RequestValue[];
  /** Why the request cannot be used yet, or null. */
  problem: string | null;
}

const EMPTY: ReadApiRequest = {
  method: null,
  path: '',
  otherAddress: null,
  query: [],
  body: null,
  values: [],
  problem: null,
};

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Reads "PUT http://host:9000/v2/lots/12/claim?day=2026-12-17" and a JSON body. Only parts of the path with a digit,
 * except versions such as "v2", are values: words such as "lots" are part of the address.
 */
export function readApiRequest(line: string, text: string, baseUrl: string): ReadApiRequest {
  if (line.trim() === '' && text.trim() === '') {
    return EMPTY;
  }
  const match = /^\s*([A-Za-z]+)\s+(\S+)(?:\s+HTTP\/[\d.]+)?\s*$/.exec(line);
  if (!match) {
    return {
      ...EMPTY,
      problem:
        line.trim() === ''
          ? 'Enter the method and the address first, for example PUT /v2/lots/12/claim'
          : 'Write the method, a space and the address, for example PUT /v2/lots/12/claim',
    };
  }
  const method = match[1].toUpperCase();
  if (!METHODS.includes(method)) {
    return { ...EMPTY, problem: `Kronos can send ${METHODS.join(', ')}, but not ${method}` };
  }
  const address = splitAddress(match[2].split('#')[0], baseUrl);
  if (address === null) {
    return {
      ...EMPTY,
      method,
      problem: 'The address has to start with / or with http:// or https://',
    };
  }
  const read = readRequest(text);
  if (read.problem) {
    return { ...EMPTY, method, problem: read.problem };
  }
  if (method === 'GET' && read.body !== null) {
    return {
      ...EMPTY,
      method,
      problem: 'A GET request has no body. Send these values as URL parameters instead.',
    };
  }
  const [path, search = ''] = address.rest.split(/\?(.*)/s);
  const query = search
    .split('&')
    .filter((part) => part !== '')
    .map((part) => {
      const [name, value = ''] = part.split(/=(.*)/s);
      return [decode(name), decode(value)] as [string, string];
    });
  const segments = path.split('/');
  const values: RequestValue[] = [
    ...segments.flatMap((segment, index) =>
      isPathValue(segment)
        ? [
            {
              place: `path:${index}`,
              name: segments.map((part, at) => (at === index ? `{${part}}` : part)).join('/'),
              kind: 'path' as const,
              value: typedText(decode(segment)),
            },
          ]
        : [],
    ),
    ...query.map(([name, value]) => ({
      place: `?${name}`,
      name,
      kind: 'query' as const,
      value: typedText(value),
    })),
    ...(read.body
      ? valuesIn(read.body).map(({ pointer, value }) => ({
          place: pointer,
          name: pointer,
          kind: 'body' as const,
          value,
        }))
      : []),
  ];
  return {
    method,
    path: path === '' ? '/' : path,
    otherAddress: address.other,
    query,
    body: read.body,
    values,
    problem: null,
  };
}

/** The request as the configuration describes it, with every decision. Undecided values stay as they were pasted. */
export function buildOperation(
  read: ReadApiRequest,
  decisions: Record<string, JsonValue>,
): JsonObject {
  const segments = read.path.split('/').map((segment, index) => {
    const decision = decisions[`path:${index}`] as JsonValue | undefined;
    return decision === undefined ? segment : String(decision);
  });
  const operation: JsonObject = { method: read.method ?? 'GET', path: segments.join('/') };
  if (read.query.length > 0) {
    operation['query'] = Object.fromEntries(
      read.query.map(([name, value]) => [name, decisions[`?${name}`] ?? value]),
    );
  }
  if (read.body !== null) {
    operation['body'] = applyDecisions(
      read.body,
      Object.fromEntries(Object.entries(decisions).filter(([place]) => place.startsWith('/'))),
    );
  }
  return operation;
}

/** Where a finding of the backend belongs among the values, or null when it belongs to the request as a whole. */
export function placeOfIssue(
  location: string,
  root: string,
  values: RequestValue[],
): string | null {
  if (location.startsWith(`${root}/query/`)) {
    return `?${location.slice(`${root}/query/`.length).replace(/~1/g, '/').replace(/~0/g, '~')}`;
  }
  if (location === `${root}/path`) {
    return values.find(({ kind }) => kind === 'path')?.place ?? null;
  }
  const body = `${root}/body`;
  if (location.startsWith(body + '/')) {
    const pointer = location.slice(body.length);
    return values.some(({ place }) => place === pointer) ? pointer : null;
  }
  return null;
}

/** A field of the Seed response that no request uses yet. Choosing it connects it. */
export interface SeedField {
  /** "users" or "spaces", and the field inside one item. */
  list: 'users' | 'spaces';
  pointer: string;
  /** Such as "accounts[].car_id". */
  label: string;
  value: JsonValue;
}

/** What a suggestion for a business request means: a Kronos value, or a field of the Seed response to connect. */
export type ApiSuggestion = Suggestion<{ variable: string } | { field: SeedField }> & {
  label: string;
};

/**
 * Suggestions for the values of a business request. A UUID becomes the unique request ID, and the only date the booking
 * date. With a real Seed response pasted in this tab, a value that equals exactly one value of it is suggested. Amounts
 * are never suggested, nor any value that two candidates share: that is a question for people.
 */
export function suggestForApiRequest(
  values: RequestValue[],
  variables: PreviewVariable[],
  seedFields: SeedField[],
  realSample: boolean,
): { suggestions: Map<string, ApiSuggestion>; alike: Map<string, string[]> } {
  const offered = new Set(variables.map(({ name }) => name));
  const pairs: { place: string; key: string; suggestion: ApiSuggestion }[] = [];
  const alike = new Map<string, string[]>();
  const dates = values.filter(({ value }) => typeof value === 'string' && DATE.test(value));

  for (const { place, value } of values) {
    if (value === NOT_KEPT || value === null || typeof value === 'boolean') {
      continue;
    }
    if (typeof value === 'string' && UUID.test(value) && offered.has('operation.uuid')) {
      pairs.push(kronos(place, 'operation.uuid', 'because the value has the form of a UUID'));
      continue;
    }
    if (dates.length === 1 && dates[0].place === place && offered.has('booking.date')) {
      pairs.push(kronos(place, 'booking.date', 'because it is the only date in this request'));
      continue;
    }
    if (!realSample) {
      continue;
    }
    const same = [
      ...variables
        .filter(({ name, sample }) => !/^(deposit|money|seed)\./.test(name) && sample !== null)
        .filter(({ sample }) => equal(value, parseSample(sample!)))
        .map(({ name }) => ({ key: name, label: valueLabel(name), target: { variable: name } })),
      ...seedFields
        .filter((field) => equal(value, field.value))
        .map((field) => ({
          key: `${field.list}:${field.pointer}`,
          label: field.label,
          target: { field },
        })),
    ];
    if (same.length === 1) {
      const [{ key, label, target }] = same;
      pairs.push({
        place,
        key,
        suggestion: {
          value: target,
          label,
          reason: `because only ${label} has the value ${String(value)} in your Seed response`,
        },
      });
    } else if (same.length > 1) {
      alike.set(
        place,
        same.map(({ label }) => label),
      );
    }
  }
  // A value that two fields of the request would get is a question too.
  const used = (key: string) => pairs.filter((pair) => pair.key === key).length;
  return {
    suggestions: new Map(
      pairs
        .filter(({ key }) => used(key) === 1)
        .map(({ place, suggestion }) => [place, suggestion]),
    ),
    alike,
  };
}

function kronos(place: string, variable: string, reason: string) {
  return {
    place,
    key: variable,
    suggestion: { value: { variable }, label: valueLabel(variable), reason },
  };
}

/** The same value, also when one is the text of a URL and the other a number. */
function equal(a: JsonValue, b: JsonValue | undefined): boolean {
  if (b === undefined || b === null || typeof b === 'object' || typeof b === 'boolean') {
    return false;
  }
  return String(a) === String(b);
}

function parseSample(sample: string): JsonValue | undefined {
  try {
    return JSON.parse(sample) as JsonValue;
  } catch {
    return undefined;
  }
}

function splitAddress(
  address: string,
  baseUrl: string,
): { rest: string; other: string | null } | null {
  const base = baseUrl.replace(/\/+$/, '');
  if (base !== '' && address.startsWith(base) && /^($|[/?])/.test(address.slice(base.length))) {
    const rest = address.slice(base.length);
    return { rest: rest.startsWith('/') ? rest : `/${rest}`, other: null };
  }
  const absolute = /^(https?:\/\/[^/?#]+)(.*)$/i.exec(address);
  if (absolute) {
    const rest = absolute[2].startsWith('/') ? absolute[2] : `/${absolute[2]}`;
    return { rest, other: absolute[1] };
  }
  return address.startsWith('/') ? { rest: address, other: null } : null;
}

function isPathValue(segment: string): boolean {
  return /\d/.test(segment) && !/^v\d+(\.\d+)*$/i.test(segment);
}

/** A number stays a number, so that it can be compared and kept with its type. */
function typedText(text: string): JsonValue {
  return /^-?(0|[1-9]\d{0,14})$/.test(text) ? Number(text) : text;
}

function decode(text: string): string {
  try {
    return decodeURIComponent(text.replace(/\+/g, ' '));
  } catch {
    return text;
  }
}
