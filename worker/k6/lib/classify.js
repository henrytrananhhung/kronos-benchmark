// Turns an answer into a normalized outcome, with the response rules of the participant configuration.
// Plain functions without k6 imports, so they can also be tested with Node.

const LONG_INTEGER = /([:[,]\s*)(-?\d{16,})(?=\s*[,\]}])/g;

/** Parses JSON. Returns undefined when the text is not JSON. */
export function parseBody(text) {
  if (!text) {
    return undefined;
  }
  try {
    // JavaScript rounds very long numbers. As text, a 64-bit ID stays exact.
    return JSON.parse(text.replace(LONG_INTEGER, '$1"$2"'));
  } catch (_) {
    return undefined;
  }
}

/** Reads a field by JSON Pointer (RFC 6901). Returns undefined when it does not exist. */
export function pointer(document, path) {
  if (path === '') {
    return document;
  }
  let value = document;
  for (const part of path.substring(1).split('/')) {
    const key = part.replace(/~1/g, '/').replace(/~0/g, '~');
    if (value === null || typeof value !== 'object' || !Object.prototype.hasOwnProperty.call(value, key)) {
      return undefined;
    }
    value = value[key];
  }
  return value;
}

/** Finds a response header, whatever its upper and lower case. */
export function header(headers, name) {
  const wanted = name.toLowerCase();
  for (const key in headers) {
    if (key.toLowerCase() === wanted) {
      return headers[key];
    }
  }
  return undefined;
}

function isAllowed(actual, allowed) {
  return Array.isArray(allowed) ? allowed.indexOf(actual) >= 0 : actual === allowed;
}

function isAllowedText(actual, allowed) {
  const values = Array.isArray(allowed) ? allowed : [allowed];
  return actual !== undefined && values.some((value) => String(value) === actual);
}

function matches(rule, status, headers, body) {
  if (rule.status.indexOf(status) < 0) {
    return false;
  }
  for (const path in rule.where) {
    const value = body() === undefined ? undefined : pointer(body(), path);
    if (value === undefined || !isAllowed(value, rule.where[path])) {
      return false;
    }
  }
  for (const name in rule.whereHeader) {
    if (!isAllowedText(header(headers, name), rule.whereHeader[name])) {
      return false;
    }
  }
  return true;
}

/** Whether the rules or the correlation need the body at all. If not, k6 can throw it away. */
export function needsBody(operation) {
  return (operation.correlation !== null && operation.correlation.from === 'response.body')
    || operation.outcomes.some((rule) => Object.keys(rule.where).length > 0);
}

/**
 * Applies the first matching rule. No answer is UNKNOWN, because the application may have done the work.
 * Returns the outcome, the reason of a rejection and the correlation ID from the answer.
 */
export function classify(operation, status, headers, text) {
  if (status === 0) {
    return { outcome: 'UNKNOWN', reason: null, correlationId: null };
  }
  let parsed;
  let isParsed = false;
  const body = () => {
    if (!isParsed) {
      parsed = parseBody(text);
      isParsed = true;
    }
    return parsed;
  };
  const rule = operation.outcomes.find((candidate) => matches(candidate, status, headers, body));
  if (rule === undefined) {
    return { outcome: 'TECHNICAL_ERROR', reason: null, correlationId: null };
  }
  let correlationId;
  if ((rule.as === 'SUCCESS' || rule.as === 'PENDING') && operation.correlation !== null) {
    const source = operation.correlation;
    if (source.from === 'response.body') {
      correlationId = body() === undefined ? undefined : pointer(body(), source.path);
    } else if (source.from === 'response.header') {
      correlationId = header(headers, source.name);
    }
  }
  const usable = typeof correlationId === 'string' || typeof correlationId === 'number';
  return { outcome: rule.as, reason: rule.reason || null, correlationId: usable ? String(correlationId) : null };
}
