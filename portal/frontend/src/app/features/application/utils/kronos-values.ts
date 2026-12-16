import { OperationName } from '../models/preview.model';
import { fieldName } from './answer-fields';
import { getAt, isContainer, isObject, JsonValue, pathOf, toPointer } from './json-document';

/** Where a value of a request comes from. */
export type Origin = 'seed' | 'kronos' | 'fixed';

export interface SeedMapping {
  credentialsExpireAt: string;
  booking: Record<'open' | 'date' | 'price', string>;
  spaces: { items: string; spaceId: string; number: string; data: Record<string, string> };
  users: {
    items: string;
    userId: string;
    headers: Record<string, { path: string; prefix: string }>;
    data: Record<string, string>;
  };
}

/** One place in a business request that uses a Kronos value. */
export interface Usage {
  variable: string;
  operation: OperationName;
  place: string;
}

export const OPERATIONS: { name: OperationName; label: string }[] = [
  { name: 'reserve', label: 'Reserve a space' },
  { name: 'spaces', label: 'View the spaces' },
  { name: 'deposit', label: 'Deposit money' },
];

const LABELS: Record<string, string> = {
  'user.userId': 'User ID',
  'user.data.vehicleId': 'Vehicle ID',
  'user.data.initialBalance': 'Opening balance',
  'space.spaceId': 'Space ID',
  'space.number': 'Space number',
  'booking.date': 'Booking date',
  'operation.uuid': 'Unique request ID',
  'batch.id': 'Test batch ID',
  'batch.runId': 'Benchmark run ID',
  'money.currency': 'Currency',
  'deposit.amount': 'Deposit amount',
  'deposit.amountMinor': 'Deposit amount in cents',
  'deposit.amountText': 'Deposit amount as text',
  'seed.offset': 'Users to skip',
  'seed.count': 'Users to create',
  'seed.totalUsers': 'Users in total',
  'seed.requiredSpaces': 'Number of spaces',
  'seed.initialBalance': 'Opening balance',
  'seed.initialBalanceMinor': 'Opening balance in cents',
  'seed.credentialsValidUntil': 'Logins valid until',
};

/** Groups of values in the order in which a list shows them. */
const GROUPS: [RegExp, string][] = [
  [/^batch\./, 'Test run'],
  [/^seed\.(offset|count|totalUsers)$/, 'Users in this call'],
  [/^seed\./, 'Each test user'],
  [/^user\./, 'Test user'],
  [/^space\./, 'Parking space'],
  [/^booking\./, 'Booking'],
  [/^(money|deposit)\./, 'Money'],
  [/^operation\./, 'This request'],
];

/** The group of a value in lists, so that people find related values together. */
export function valueGroup(variable: string): string {
  if (variable === 'seed.requiredSpaces') {
    return 'Parking spaces';
  }
  return GROUPS.find(([pattern]) => pattern.test(variable))?.[1] ?? 'Other values';
}

/** Values in groups, in a fixed order of the groups and in the given order inside each group. */
export function groupValues<T extends { name: string }>(
  values: T[],
): { label: string; values: T[] }[] {
  const order = [...GROUPS.map(([, label]) => label), 'Parking spaces', 'Other values'];
  const groups = new Map<string, T[]>();
  for (const value of values) {
    const label = valueGroup(value.name);
    groups.set(label, [...(groups.get(label) ?? []), value]);
  }
  return [...groups.entries()]
    .sort(([a], [b]) => order.indexOf(a) - order.indexOf(b))
    .map(([label, members]) => ({ label, values: members }));
}

/** The name of a value for people. Values that participants add themselves keep their own name. */
export function valueLabel(variable: string): string {
  return LABELS[variable] ?? variable.replace(/^(user|space)\.data\./, '');
}

export function originOf(variable: string): Origin {
  return /^(user|space|booking)\./.test(variable) ? 'seed' : 'kronos';
}

/** The field of the seed answer behind a value, such as "accounts[].car_id". */
export function seedField(variable: string, mapping: SeedMapping): string | null {
  const [group, name, key] = variable.split('.');
  if (group === 'booking' && name === 'date') {
    return fieldName(mapping.booking.date);
  }
  if (group !== 'user' && group !== 'space') {
    return null;
  }
  const list = group === 'user' ? mapping.users : mapping.spaces;
  const pointer =
    name === 'data' ? list.data[key] : (list as unknown as Record<string, string>)[name];
  return pointer === undefined ? null : `${fieldName(list.items)}[].${fieldName(pointer)}`;
}

/** The fields of the standard seed format. What users and spaces carry besides depends on the answer. */
export function standardMapping(answer: JsonValue | undefined): SeedMapping {
  const names = (...path: string[]) => {
    const group = getAt(answer, path);
    return isObject(group) ? Object.keys(group) : [];
  };
  const pointers = (group: string, keys: string[]) =>
    Object.fromEntries(keys.map((key) => [key, toPointer([group, key])]));
  const headers = names('users', '0', 'headers');
  return {
    credentialsExpireAt: '/credentialsExpireAt',
    booking: { open: '/booking/open', date: '/booking/date', price: '/booking/price' },
    spaces: {
      items: '/spaces',
      spaceId: '/spaceId',
      number: '/number',
      data: pointers('data', names('spaces', '0', 'data')),
    },
    users: {
      items: '/users',
      userId: '/userId',
      headers: Object.fromEntries(
        (headers.length ? headers : ['Authorization']).map((name) => [
          name,
          { path: toPointer(['headers', name]), prefix: '' },
        ]),
      ),
      data: {
        ...pointers('data', names('users', '0', 'data')),
        initialBalance: '/data/initialBalance',
      },
    },
  };
}

/** The mapping of a configuration. A configuration may be unfinished, so missing parts are empty. */
export function readMapping(response: JsonValue): SeedMapping {
  const text = (...path: string[]) => {
    const value = getAt(response, path);
    return typeof value === 'string' ? value : '';
  };
  const keys = (...path: string[]) => {
    const value = getAt(response, path);
    return isObject(value) ? Object.keys(value) : [];
  };
  const data = (list: string) =>
    Object.fromEntries(keys(list, 'data').map((key) => [key, text(list, 'data', key)]));
  return {
    credentialsExpireAt: text('credentialsExpireAt'),
    booking: {
      open: text('booking', 'open'),
      date: text('booking', 'date'),
      price: text('booking', 'price'),
    },
    spaces: {
      items: text('spaces', 'items'),
      spaceId: text('spaces', 'spaceId'),
      number: text('spaces', 'number'),
      data: data('spaces'),
    },
    users: {
      items: text('users', 'items'),
      userId: text('users', 'userId'),
      headers: Object.fromEntries(
        keys('users', 'headers').map((name) => [
          name,
          {
            path: text('users', 'headers', name, 'path'),
            prefix: text('users', 'headers', name, 'prefix'),
          },
        ]),
      ),
      data: data('users'),
    },
  };
}

const PLACEHOLDER = /\{\{\s*([^{}\s]+)\s*}}/g;

/** The value that a text stands for, when it is exactly one placeholder. */
export function variableOf(value: JsonValue | undefined): string | null {
  return typeof value === 'string' ? (/^\{\{\s*([^{}\s]+)\s*}}$/.exec(value)?.[1] ?? null) : null;
}

export function variablesIn(text: string): string[] {
  return [...text.matchAll(PLACEHOLDER)].map((match) => match[1]);
}

export function placeholder(variable: string): string {
  return `{{${variable}}}`;
}

/** Every place where the business requests use a Kronos value. */
export function usagesIn(configuration: JsonValue | undefined): Usage[] {
  return OPERATIONS.flatMap(({ name }) =>
    ['path', 'query', 'headers', 'body'].flatMap((part) =>
      texts(getAt(configuration, ['operations', name, part]), []).flatMap(([pointer, text]) =>
        variablesIn(text).map((variable) => ({
          variable,
          operation: name,
          place: pointer === '' ? part : `${part}: ${fieldName(pointer)}`,
        })),
      ),
    ),
  );
}

function texts(value: JsonValue | undefined, path: string[]): [string, string][] {
  if (typeof value === 'string') {
    return [[toPointer(path), value]];
  }
  return isContainer(value)
    ? Object.entries(value).flatMap(([key, child]) => texts(child as JsonValue, [...path, key]))
    : [];
}

/** The value of a mapped field in the sample answer. */
export function mappedValue(answer: JsonValue | undefined, pointer: string): JsonValue | undefined {
  return getAt(answer, pathOf(pointer));
}
