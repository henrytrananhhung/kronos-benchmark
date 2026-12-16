export type JsonValue = string | number | boolean | null | JsonObject | JsonValue[];
export interface JsonObject {
  [key: string]: JsonValue;
}
/** Names of fields from the outside to the inside. Items of a list have their position as name. */
export type JsonPath = readonly string[];

export function isObject(value: JsonValue | undefined): value is JsonObject {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

export function isContainer(value: JsonValue | undefined): value is JsonObject | JsonValue[] {
  return typeof value === 'object' && value !== null;
}

export function getAt(root: JsonValue | undefined, path: JsonPath): JsonValue | undefined {
  let value = root;
  for (const key of path) {
    if (!isContainer(value) || !Object.hasOwn(value, key)) {
      return undefined;
    }
    value = (value as JsonObject)[key];
  }
  return value;
}

/** Every single value of a document with its place. Empty groups and lists have no value. */
export function leavesIn(
  root: JsonValue,
  path: string[] = [],
): { path: string[]; value: JsonValue }[] {
  return isContainer(root)
    ? Object.entries(root).flatMap(([key, child]) => leavesIn(child as JsonValue, [...path, key]))
    : [{ path, value: root }];
}

/** A copy with one changed value. Everything else stays as it is, also fields that nobody knows. */
export function setAt(root: JsonValue | undefined, path: JsonPath, value: JsonValue): JsonValue {
  if (path.length === 0) {
    return value;
  }
  const [key, ...rest] = path;
  if (Array.isArray(root)) {
    const copy = [...root];
    copy[Number(key)] = setAt(root[Number(key)], rest, value);
    return copy;
  }
  const object = isObject(root) ? root : {};
  return { ...object, [key]: setAt(object[key], rest, value) };
}

/** A copy without one value. With prune, groups that become empty disappear too. */
export function removeAt(root: JsonValue, path: JsonPath, prune = false): JsonValue {
  const [key, ...rest] = path;
  if (Array.isArray(root)) {
    return rest.length === 0
      ? root.filter((_, index) => index !== Number(key))
      : root.map((item, index) => (index === Number(key) ? removeAt(item, rest, prune) : item));
  }
  if (!isObject(root) || !Object.hasOwn(root, key)) {
    return root;
  }
  if (rest.length > 0) {
    const child = removeAt(root[key], rest, prune);
    if (!prune || !isContainer(child) || Object.keys(child).length > 0) {
      return { ...root, [key]: child };
    }
  }
  return Object.fromEntries(Object.entries(root).filter(([name]) => name !== key));
}

/** A copy in which one field has another name at the same place. */
export function renameAt(root: JsonValue, path: JsonPath, name: string): JsonValue {
  const parent = getAt(root, path.slice(0, -1));
  if (!isObject(parent)) {
    return root;
  }
  const old = path[path.length - 1];
  const renamed = Object.fromEntries(
    Object.entries(parent).map(([key, value]) => [key === old ? name : key, value]),
  );
  return setAt(root, path.slice(0, -1), renamed);
}

/** The name itself, or with a number behind it when it exists already. */
export function freeName(name: string, used: string[]): string {
  let free = name;
  for (let number = 2; used.includes(free); number++) {
    free = name + number;
  }
  return free;
}

export function toPointer(path: JsonPath): string {
  return path.map((key) => '/' + key.replaceAll('~', '~0').replaceAll('/', '~1')).join('');
}

export function pathOf(pointer: string): string[] {
  return pointer
    .split('/')
    .slice(1)
    .map((key) => key.replaceAll('~1', '/').replaceAll('~0', '~'));
}

// A text, or a number outside of texts.
const TOKEN = /"(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g;

/** Whether the browser would change a number when it writes the JSON again, for example a very large ID. */
export function hasInexactNumber(text: string): boolean {
  return (text.match(TOKEN) ?? []).some(isInexact);
}

/** Reads JSON only for showing it. Numbers that the browser would round become texts. */
export function parseForDisplay(text: string): JsonValue | undefined {
  try {
    return JSON.parse(
      text.replace(TOKEN, (token) => (isInexact(token) ? `"${token}"` : token)),
    ) as JsonValue;
  } catch {
    return undefined;
  }
}

function isInexact(token: string): boolean {
  return !token.startsWith('"') && exactValue(token) !== exactValue(String(Number(token)));
}

/** The same text for the same number, whatever way it is written: 10.00, 1e1 and 10 are equal. */
function exactValue(number: string): string {
  const [mantissa, exponent = '0'] = number.toLowerCase().replace('-', '').split('e');
  const [whole, fraction = ''] = mantissa.split('.');
  const digits = (whole + fraction).replace(/^0+/, '');
  const significant = digits.replace(/0+$/, '');
  return significant === ''
    ? '0'
    : `${significant}e${Number(exponent) - fraction.length + digits.length - significant.length}`;
}
