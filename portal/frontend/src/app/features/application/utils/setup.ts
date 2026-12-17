import { ValidationIssue } from '../../../shared/models/validation-issue.model';
import { OperationName, OPERATIONS } from '../../../shared/models/operations';
import { fieldName } from './answer-fields';
import { pathOf, toPointer } from './json-document';
import { valueLabel } from './kronos-values';

export type StepId = 'connection' | 'test-data' | 'apis' | 'review' | 'trial';

export const STEPS: { id: StepId; label: string }[] = [
  { id: 'connection', label: 'Connection' },
  { id: 'test-data', label: 'Test data' },
  { id: 'apis', label: 'Business APIs' },
  { id: 'review', label: 'Review' },
  { id: 'trial', label: 'Integration trial' },
];

/** The steps in which something is entered. */
export type EntryStep = 'connection' | 'test-data' | 'apis';
export const ENTRY_STEPS: EntryStep[] = ['connection', 'test-data', 'apis'];

/** The sections of one business API. */
export type ApiPart = 'request' | 'responses' | 'id' | 'board';

/** Something that a person still has to enter or correct, in the words of the pages. */
export interface OpenPoint {
  step: EntryStep;
  /** Part of the step, for a direct link. */
  link: { api?: OperationName; part?: 'request' | 'answer' | ApiPart };
  kind: 'missing' | 'wrong' | 'hint';
  /** The place in the configuration, as a JSON Pointer. The management key has its own name, because it is stored apart. */
  place: string;
  text: string;
  hint: string | null;
}

/** Names of places in the configuration. A missing group means that each of its parts is missing. */
const NAMES: Record<string, string> = {
  '/application/name': 'Name of your application',
  '/application/id': 'Short ID of your application',
  '/application/baseUrl': 'Address of your application',
  '/managementAuth/type': 'How Seed, Audit and Cleanup are protected',
  '/managementAuth/header': 'Name of the header with the management key',
  '/managementPaths/seed': 'Path of the Seed API',
  '/managementPaths/audit': 'Path of the Audit API',
  '/managementPaths/cleanup': 'Path of the Cleanup API',
  '/money/unit': 'How your Seed API writes amounts',
  '/money/currency': 'Currency',
  '/money/decimals': 'Digits after the decimal point',
  '/seed/request/body': 'Request of your Seed API',
  '/seed/response/users/items': 'List of users',
  '/seed/response/users/userId': 'User ID',
  '/seed/response/users/data/initialBalance': 'Opening balance',
  '/seed/response/users/headers': 'Login of the user',
  '/seed/response/spaces/items': 'List of spaces',
  '/seed/response/spaces/spaceId': 'Space ID',
  '/seed/response/spaces/number': 'Space number',
  '/seed/response/booking/open': 'Booking is open',
  '/seed/response/booking/date': 'Booking date',
  '/seed/response/booking/price': 'Price of a reservation',
  '/seed/response/credentialsExpireAt': 'Logins are valid until',
};
const PARTS_OF_AN_API: Record<string, string> = {
  method: 'method',
  path: 'path',
  outcomes: 'meaning of the answers',
  board: 'how to read the spaces',
};

export function openPoints(issues: ValidationIssue[]): OpenPoint[] {
  const missing = issues.map((issue) => issue.missing);
  return inOrder(
    // The page makes the ID from the name, so without a name there is only one thing to enter.
    (missing.includes('/application/name')
      ? issues.filter((issue) => issue.missing !== '/application/id')
      : issues
    ).flatMap((issue) =>
      issue.missing === null
        ? [found(issue)]
        : partsOf(issue.missing).map((place) => ({
            ...linkOf(place),
            kind: 'missing' as const,
            place,
            text: isApi(place)
              ? `${nameOf(place)} is not described yet`
              : `${nameOf(place)} is missing`,
            hint: null,
          })),
    ),
  );
}

/** The place of the management key among the open points. It is not part of the configuration. */
export const KEY = '/managementKey';

/**
 * The points with the management key, which is not part of the configuration, after those of the connection. The key is
 * ready when it is saved, or when the application needs none.
 */
export function withKey(points: OpenPoint[], keyReady: boolean): OpenPoint[] {
  const key: OpenPoint = {
    step: 'connection',
    link: {},
    kind: 'missing',
    place: KEY,
    text: 'Management key is missing',
    hint: null,
  };
  return keyReady ? points : inOrder([...points, key]);
}

/** In the order of the pages. */
function inOrder(points: OpenPoint[]): OpenPoint[] {
  const position = ({ step, link }: OpenPoint) =>
    ENTRY_STEPS.indexOf(step) * 10 + OPERATIONS.findIndex(({ name }) => name === link.api);
  return points.sort((a, b) => position(a) - position(b));
}

function isApi(place: string): boolean {
  return OPERATIONS.some(({ name }) => place === `/operations/${name}`);
}

function found(issue: ValidationIssue): OpenPoint {
  return {
    ...linkOf(issue.location),
    kind: issue.severity === 'ERROR' ? 'wrong' : 'hint',
    place: issue.location,
    text: `${nameOf(issue.location)}: ${inWords(issue.message)}`,
    hint: issue.hint && inWords(issue.hint),
  };
}

/** A missing group as its required parts, so that people see everything that is still to do. */
function partsOf(place: string): string[] {
  if (place === '/operations') {
    return OPERATIONS.map(({ name }) => `/operations/${name}`);
  }
  const parts = Object.keys(NAMES).filter((name) => name.startsWith(place + '/'));
  return parts.length > 0 && !(place in NAMES) ? parts : [place];
}

/** The place without the syntax of the configuration file. */
export function nameOf(place: string): string {
  if (place in NAMES) {
    return NAMES[place];
  }
  const [group, operation, part, ...rest] = pathOf(place);
  const api = OPERATIONS.find(({ name }) => name === operation);
  if (group === 'operations' && api) {
    if (part === undefined) {
      return `“${api.label}”`;
    }
    const inside = rest.length > 0 && part !== 'outcomes' ? ` ${fieldName(toPointer(rest))}` : '';
    return `“${api.label}”, ${PARTS_OF_AN_API[part] ?? part}${inside}`;
  }
  const parent = Object.keys(NAMES).find((name) => place.startsWith(name + '/'));
  return parent
    ? `${NAMES[parent]}, ${fieldName(place.slice(parent.length))}`
    : fieldName(place) || 'Configuration';
}

/** Replaces placeholders such as {{batch.id}} by the names that the pages use. */
export function inWords(text: string): string {
  return text.replace(
    /"?\{\{\s*([^{}\s]+)\s*}}"?/g,
    (_, variable: string) => `“${valueLabel(variable)}”`,
  );
}

function linkOf(place: string): Pick<OpenPoint, 'step' | 'link'> {
  const [group, name] = pathOf(place);
  if (group === 'operations') {
    const api = OPERATIONS.find((operation) => operation.name === name)?.name;
    return { step: 'apis', link: api ? { api, part: apiPartOf(place, api) ?? 'request' } : {} };
  }
  if (group === 'seed') {
    return { step: 'test-data', link: { part: name === 'request' ? 'request' : 'answer' } };
  }
  return { step: group === 'money' ? 'test-data' : 'connection', link: {} };
}

export interface StepState {
  kind: 'done' | 'open' | 'wrong';
  label: string;
}

/** What is left in one step. The findings come from the backend, so "complete" is decided there. */
export function stepState(step: EntryStep, points: OpenPoint[], keyReady: boolean): StepState {
  return stateOf(withKey(points, keyReady).filter((point) => point.step === step));
}

/** What is left in one part of a page, which holds the given places and everything inside them. */
export function sectionState(points: OpenPoint[], places: string[]): StepState {
  return stateOf(
    points.filter(({ place }) =>
      places.some((inside) => place === inside || place.startsWith(inside + '/')),
    ),
  );
}

function stateOf(own: OpenPoint[]): StepState {
  const wrong = own.filter((point) => point.kind === 'wrong').length;
  const missing = own.filter((point) => point.kind === 'missing').length;
  if (wrong > 0) {
    return { kind: 'wrong', label: `${wrong} to correct` };
  }
  return missing > 0
    ? { kind: 'open', label: `${missing} to do` }
    : { kind: 'done', label: 'Complete' };
}

/** The first step in which something is left, or null when the setup is complete. */
export function firstOpenStep(issues: ValidationIssue[], keyReady: boolean): EntryStep | null {
  const points = openPoints(issues);
  return ENTRY_STEPS.find((step) => stepState(step, points, keyReady).kind !== 'done') ?? null;
}

/** A short ID from a name: "Città Park 2" becomes "citta-park-2". */
export function idFrom(name: string): string {
  const id = name
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/đ/gi, 'd')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .slice(0, 50)
    .replace(/^-+|-+$/g, '');
  return id.length >= 2 ? id : id === '' ? '' : `app-${id}`;
}

/**
 * The section of a business API that a place belongs to, or null for another place. The API as a whole counts as its
 * request, because that is where it is described first.
 */
export function apiPartOf(place: string, operation: OperationName, text = ''): ApiPart | null {
  const root = `/operations/${operation}`;
  if (place !== root && !place.startsWith(root + '/')) {
    return null;
  }
  const [part] = pathOf(place.slice(root.length));
  switch (part) {
    case 'outcomes':
      return 'responses';
    case 'correlation':
      return 'id';
    case 'board':
      return 'board';
    case undefined:
      // "PENDING answers need correlation" is about the responses.
      return /PENDING|correlation/i.test(text) ? 'responses' : 'request';
    default:
      return 'request';
  }
}

/** What is left in each section of a business API. */
export function apiStates(
  points: OpenPoint[],
  operation: OperationName,
): Record<ApiPart, StepState> {
  const of = (part: ApiPart) =>
    stateOf(points.filter((point) => apiPartOf(point.place, operation, point.text) === part));
  return { request: of('request'), responses: of('responses'), id: of('id'), board: of('board') };
}
