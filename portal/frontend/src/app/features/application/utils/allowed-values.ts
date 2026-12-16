import { JsonValue } from './json-document';

/** Writes allowed values the way people type them: OK, DONE. Quotes only where the kind would be unclear. */
export function showValues(allowed: JsonValue | undefined): string {
  const values = Array.isArray(allowed) ? allowed : allowed === undefined ? [] : [allowed];
  return values
    .map((value) => {
      if (typeof value !== 'string') {
        return JSON.stringify(value);
      }
      const read = readList(value);
      return value !== '' && read.length === 1 && read[0] === value ? value : JSON.stringify(value);
    })
    .join(', ');
}

/** Reads typed values. 5, true and null keep their kind, "5" in quotes is a text. */
export function readValues(text: string): JsonValue {
  const values = readList(text);
  return values.length === 1 ? values[0] : values;
}

function readList(text: string): JsonValue[] {
  const parts = text.match(/"(?:[^"\\]|\\.)*"|[^,]+/g) ?? [];
  const values = parts.map((part) => part.trim()).filter((part) => part !== '');
  return values.length === 0 ? [''] : values.map(readOne);
}

function readOne(text: string): JsonValue {
  try {
    const value = JSON.parse(text) as JsonValue;
    return typeof value === 'object' && value !== null ? text : value;
  } catch {
    return text;
  }
}
