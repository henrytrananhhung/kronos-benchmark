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
import { hasLiteralText, hidesValue, maskedUrl } from './suggestions';

/** A pasted request and what people have decided about its values. Undecided values are not in "decisions". */
export interface PastedRequest {
  /** Method and address of a business request, such as "PUT /v2/lots/12/claim". A Seed request has none. */
  line?: string;
  /** The JSON body. */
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
  // A business request without a body, such as a GET, still has a request line worth keeping.
  const bodyless = pasted.line !== undefined && pasted.text.trim() === '';
  if (body === null && !bodyless) {
    return null;
  }
  const hidden = body ? valuesIn(body).filter(({ pointer }) => hidesValue(pointer)) : [];
  const masked = hidden.reduce<JsonValue>(
    (root, { pointer }) => setAt(root, pathOf(pointer), NOT_KEPT),
    body ?? {},
  );
  return {
    ...(pasted.line === undefined
      ? {}
      : { line: maskedUrl(pasted.line).replaceAll('•••', encodeURIComponent(NOT_KEPT)) }),
    text: bodyless ? '' : JSON.stringify(masked, null, 2),
    decisions: safeDecisions(pasted.decisions),
  };
}

/**
 * The name of a place for the rules about secrets: a URL parameter "?access_key" counts like a body field
 * "/access_key". Parts of a path have no name.
 */
export function nameOfPlace(place: string): string {
  if (place.startsWith('?')) {
    return '/' + place.slice(1);
  }
  return place.startsWith('path:') ? '/path' : place;
}

/**
 * Decisions that may outlive the tab. For a field that looks like a secret, only placeholders are safe: a text such as
 * "{{batch.id}}:my-password" would keep the password.
 */
function safeDecisions(decisions: Record<string, JsonValue>): Record<string, JsonValue> {
  return Object.fromEntries(
    Object.entries(decisions).filter(
      ([place, decision]) =>
        !hidesValue(nameOfPlace(place)) ||
        (hasVariables(decision) && !hasLiteralText(String(decision))),
    ),
  );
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
    example: hidesValue(nameOfPlace(pointer)) ? '•••' : shortText(value),
    kind: 'fixed',
  };
}
