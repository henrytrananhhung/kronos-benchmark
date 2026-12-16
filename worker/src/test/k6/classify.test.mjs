// Run with: node --test "worker/src/test/k6/*.test.mjs"
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { classify, needsBody, parseBody, pointer } from '../../../k6/lib/classify.js';

/** Operations of an example configuration, in the form in which Java writes them to settings.json. */
function operations(example) {
  const file = new URL(`../../../../contract/examples/${example}.json`, import.meta.url);
  const all = JSON.parse(readFileSync(file, 'utf8')).operations;
  for (const operation of Object.values(all)) {
    operation.correlation ??= null;
    for (const rule of operation.outcomes) {
      rule.where ??= {};
      rule.whereHeader ??= {};
    }
  }
  return all;
}

const standard = operations('standard-seed');
const custom = operations('custom-api');

test('the first matching rule decides', () => {
  assert.deepEqual(classify(standard.reserve, 201, {}, '{"reservationId":"r-1"}'),
    { outcome: 'SUCCESS', reason: null, correlationId: 'r-1' });
  assert.deepEqual(classify(standard.reserve, 409, {}, '{"code":"SPACE_ALREADY_RESERVED"}'),
    { outcome: 'REJECTED', reason: 'SPACE_TAKEN', correlationId: null });
  assert.equal(classify(standard.reserve, 503, {}, '').outcome, 'CAPACITY_ERROR');
});

test('HTTP 200 with a refusal in the body is a refusal, and the ID can come from a header', () => {
  assert.deepEqual(classify(custom.reserve, 200, { 'x-claim-number': 'r-7' }, '{"result":"OK"}'),
    { outcome: 'SUCCESS', reason: null, correlationId: 'r-7' });
  assert.deepEqual(classify(custom.reserve, 200, {}, '{"result":"DENIED","why":"ONE_PER_CAR"}'),
    { outcome: 'REJECTED', reason: 'ALREADY_HAS_SPACE', correlationId: null });
});

test('no answer is unknown, and an answer without a rule is an error, never a success', () => {
  assert.equal(classify(standard.reserve, 0, {}, null).outcome, 'UNKNOWN');
  assert.equal(classify(standard.reserve, 409, {}, '{"code":"OTHER"}').outcome, 'TECHNICAL_ERROR');
  assert.equal(classify(standard.reserve, 302, {}, '').outcome, 'TECHNICAL_ERROR');
  assert.equal(classify(custom.reserve, 200, {}, '{"result":"OTHER"}').outcome, 'TECHNICAL_ERROR');
  assert.equal(classify(custom.reserve, 200, {}, '<html>').outcome, 'TECHNICAL_ERROR');
});

test('a 64-bit ID stays exact', () => {
  assert.equal(parseBody('{"id":9223372036854775807,"text":"a"}').id, '9223372036854775807');
  assert.equal(classify(standard.reserve, 201, {}, '{"reservationId":9223372036854775807}').correlationId,
    '9223372036854775807');
});

test('pointers follow RFC 6901 and never reach inherited fields', () => {
  assert.equal(pointer({ 'a/b': [{ '~': 5 }] }, '/a~1b/0/~0'), 5);
  assert.equal(pointer({}, '/constructor'), undefined);
  assert.equal(pointer({ a: null }, '/a/b'), undefined);
});

test('the body is read only when a rule needs it', () => {
  assert.equal(needsBody(standard.reserve), true);
  assert.equal(needsBody(standard.deposit), false);
  assert.equal(needsBody(custom.deposit), true);
});
