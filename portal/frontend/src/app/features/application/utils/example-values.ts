import { JsonObject, JsonValue, pathOf, setAt } from './json-document';
import { SeedMapping } from './kronos-values';

/** Invented values, so that requests can be shown before somebody has pasted a real answer. */
const VALUES = {
  userId: 1001,
  spaceId: 12,
  number: 12,
  open: true,
  date: '2026-12-17',
  credentialsExpireAt: '2026-12-16T12:00:00Z',
};

/**
 * An invented seed answer that has every connected field. Its types may differ from the real application.
 *
 * @param inMinorUnits whether amounts are written in cents
 */
export function exampleAnswer(mapping: SeedMapping, inMinorUnits: boolean): JsonValue {
  const factor = inMinorUnits ? 100 : 1;
  const user = item([
    ...Object.entries(mapping.users.data).map(([name, pointer]): [string, JsonValue] => [
      pointer,
      name === 'initialBalance' ? 100 * factor : dataValue(name),
    ]),
    ...Object.values(mapping.users.headers).map(({ path }): [string, JsonValue] => [
      path,
      'example-login',
    ]),
    [mapping.users.userId, VALUES.userId],
  ]);
  const space = item([
    ...Object.entries(mapping.spaces.data).map(([name, pointer]): [string, JsonValue] => [
      pointer,
      dataValue(name),
    ]),
    [mapping.spaces.number, VALUES.number],
    [mapping.spaces.spaceId, VALUES.spaceId],
  ]);
  return item([
    [mapping.credentialsExpireAt, VALUES.credentialsExpireAt],
    [mapping.booking.open, VALUES.open],
    [mapping.booking.date, VALUES.date],
    [mapping.booking.price, 10 * factor],
    [mapping.spaces.items, [space]],
    [mapping.users.items, [user]],
  ]);
}

/**
 * An invented answer in the standard format.
 *
 * @param userData names of the fields under "data" of a user that the business requests use
 */
export function standardAnswer(
  userData: string[],
  spaceData: string[],
  inMinorUnits: boolean,
): JsonValue {
  const data = (names: string[]) =>
    Object.fromEntries(names.map((name) => [name.split('.')[0], dataValue(name)]));
  const factor = inMinorUnits ? 100 : 1;
  return {
    batchId: '20261216-101500-a1b2c3-trial',
    credentialsExpireAt: VALUES.credentialsExpireAt,
    booking: { open: VALUES.open, date: VALUES.date, price: 10 * factor },
    spaces: [{ spaceId: VALUES.spaceId, number: VALUES.number, data: data(spaceData) }],
    users: [
      {
        userId: String(VALUES.userId),
        headers: { Authorization: 'Bearer example-login' },
        data: { ...data(['vehicleId', ...userData]), initialBalance: 100 * factor },
      },
    ],
  };
}

/** IDs are mostly numbers, everything else is mostly text. */
function dataValue(name: string): JsonValue {
  return /id$/i.test(name) ? 2001 : `example-${name}`;
}

function item(fields: [string, JsonValue][]): JsonObject {
  let root: JsonValue = {};
  for (const [pointer, value] of fields.filter(([place]) => place !== '')) {
    root = setAt(root, pathOf(pointer), value);
  }
  return root as JsonObject;
}
