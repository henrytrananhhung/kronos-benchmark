import { getAt, isContainer, JsonValue, pathOf, toPointer } from './json-document';

/** A field of an answer that can be chosen from a list. */
export interface AnswerField {
  pointer: string;
  value: JsonValue;
}

/** All single values of an answer. Of a list, only the first item. */
export function fieldsIn(answer: JsonValue | undefined, path: string[] = []): AnswerField[] {
  if (answer === undefined) {
    return [];
  }
  if (!isContainer(answer)) {
    return [{ pointer: toPointer(path), value: answer }];
  }
  const entries = Array.isArray(answer)
    ? Object.entries(answer.slice(0, 1))
    : Object.entries(answer);
  return entries.flatMap(([key, value]) => fieldsIn(value, [...path, key]));
}

/** All lists of an answer that are not inside another list. */
export function listsIn(answer: JsonValue | undefined, path: string[] = []): AnswerField[] {
  if (Array.isArray(answer)) {
    return [{ pointer: toPointer(path), value: answer }];
  }
  return isContainer(answer)
    ? Object.entries(answer).flatMap(([key, value]) => listsIn(value, [...path, key]))
    : [];
}

/** The first item of a list in an answer. */
export function firstItem(answer: JsonValue | undefined, list: string): JsonValue | undefined {
  return getAt(answer, [...pathOf(list), '0']);
}

/** The place of a field the way most people write it, such as "window.day". */
export function fieldName(pointer: string): string {
  const path = pathOf(pointer);
  return path.some((key) => key === '' || /[./\s]/.test(key)) ? pointer : path.join('.');
}

/** Reads what people type: "window.day" or "/window/day". */
export function pointerFrom(typed: string): string {
  const text = typed.trim();
  return text === '' || text.startsWith('/')
    ? text
    : toPointer(
        text
          .replace(/\[(\d*)]/g, '.$1')
          .split('.')
          .filter(Boolean),
      );
}

/** A value on one line. */
export function shortText(value: JsonValue | undefined): string {
  if (value === undefined) {
    return '';
  }
  if (Array.isArray(value)) {
    return value.length === 1 ? 'list with 1 item' : `list with ${value.length} items`;
  }
  const text = JSON.stringify(value);
  return text.length > 60 ? text.slice(0, 57) + '…' : text;
}
