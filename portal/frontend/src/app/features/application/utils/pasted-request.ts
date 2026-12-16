import {
  hasInexactNumber,
  isObject,
  JsonObject,
  JsonValue,
  leavesIn,
  pathOf,
  setAt,
  toPointer,
} from './json-document';
import { AnswerField, shortText } from './answer-fields';
import { valueLabel, variableOf, variablesIn } from './kronos-values';
import { inWords } from './setup';
import { hidesValue } from './suggestions';

/** A pasted request and what people have decided about its values. Undecided values are not in "decisions". */
export interface PastedRequest {
  text: string;
  /** Place of a value, and what Kronos writes there: a placeholder, a text with placeholders or a fixed value. */
  decisions: Record<string, JsonValue>;
}

export const NOTHING_PASTED: PastedRequest = { text: '', decisions: {} };

export interface ReadRequest {
  body: JsonObject | null;
  /** Why the text cannot be used, or null. */
  problem: string | null;
}

/** Reads a pasted body. Nothing is changed on the way: a number that would be rounded is refused. */
export function readRequest(text: string): ReadRequest {
  if (text.trim() === '') {
    return { body: null, problem: null };
  }
  let body: JsonValue;
  try {
    body = JSON.parse(text) as JsonValue;
  } catch {
    return {
      body: null,
      problem:
        'This is not valid JSON yet. Paste only the body of the request, from the first { to the last }.',
    };
  }
  if (!isObject(body)) {
    return { body: null, problem: 'The body of the request has to be an object: { … }' };
  }
  if (hasInexactNumber(text)) {
    return {
      body: null,
      problem:
        'One number has so many digits that a browser would round it. Use a shorter example number.',
    };
  }
  return { body, problem: null };
}

export function valuesIn(body: JsonObject): AnswerField[] {
  return leavesIn(body).map(({ path, value }) => ({ pointer: toPointer(path), value }));
}

/** The body with all decisions. Undecided values stay as they were pasted. */
export function applyDecisions(body: JsonObject, decisions: Record<string, JsonValue>): JsonObject {
  return valuesIn(body)
    .filter(({ pointer }) => pointer in decisions)
    .reduce<JsonValue>(
      (root, { pointer }) => setAt(root, pathOf(pointer), decisions[pointer]),
      body,
    ) as JsonObject;
}

/**
 * Decisions that still make sense after the pasted text has changed. A connected value stays connected. A fixed value
 * stays only when it is still the pasted one, because people have confirmed exactly that value.
 */
export function keepDecisions(
  body: JsonObject,
  decisions: Record<string, JsonValue>,
): Record<string, JsonValue> {
  return Object.fromEntries(
    valuesIn(body)
      .filter(({ pointer, value }) => {
        const decision = decisions[pointer] as JsonValue | undefined;
        return decision !== undefined && (decision === value || hasVariables(decision));
      })
      .map(({ pointer }) => [pointer, decisions[pointer]]),
  );
}

function hasVariables(decision: JsonValue): boolean {
  return typeof decision === 'string' && variablesIn(decision).length > 0;
}

/** Stands for a pasted value that was not kept, because it looked like a secret or a login. */
export const NOT_KEPT = '••• not kept';

/**
 * The part of a pasted request that may outlive the browser tab. Values that look like secrets or logins are replaced,
 * and so are decisions that would keep such a value. A text that is no JSON cannot be checked, so nothing of it is kept.
 */
export function safeToKeep(pasted: PastedRequest): PastedRequest | null {
  const { body } = readRequest(pasted.text);
  if (body === null) {
    return null;
  }
  const hidden = valuesIn(body).filter(({ pointer }) => hidesValue(pointer));
  const masked = hidden.reduce<JsonValue>(
    (root, { pointer }) => setAt(root, pathOf(pointer), NOT_KEPT),
    body,
  );
  const decisions = Object.fromEntries(
    Object.entries(pasted.decisions).filter(
      ([pointer, decision]) => !hidesValue(pointer) || hasVariables(decision),
    ),
  );
  return { text: JSON.stringify(masked, null, 2), decisions };
}

/** What Kronos writes into one field of a request, in words, and an example of it. */
export interface DescribedValue {
  label: string;
  example: string;
  kind: 'kronos' | 'fixed' | 'text';
}

/**
 * Describes a decided value of a request: a Kronos value, a fixed value or a text with values. Fixed values of secrets
 * and logins are not repeated.
 */
export function describeValue(
  pointer: string,
  value: JsonValue,
  variables: { name: string; sample: string | null }[],
): DescribedValue {
  const variable = variableOf(value);
  if (variable !== null) {
    const sample = variables.find(({ name }) => name === variable)?.sample;
    return { label: valueLabel(variable), example: sample ?? '', kind: 'kronos' };
  }
  if (typeof value === 'string' && variablesIn(value).length > 0) {
    return { label: inWords(value), example: '', kind: 'text' };
  }
  return {
    label: 'Always the same',
    example: hidesValue(pointer) ? '•••' : shortText(value),
    kind: 'fixed',
  };
}
