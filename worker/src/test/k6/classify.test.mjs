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
const asynchronous = operations('asynchronous');
const hybrid = operations('mock-hybrid');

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

test('an accepted request is pending and keeps the ID from the body', () => {
  assert.deepEqual(classify(asynchronous.reserve, 202, {}, '{"data":{"requestId":"Q-1"}}'),
    { outcome: 'PENDING', reason: null, correlationId: 'Q-1' });
  assert.equal(needsBody(asynchronous.reserve), true);
});

test('an accepted request without its ID stays pending, so that its outcome is missing and not invented', () => {
  for (const body of ['', '<html>', '{"data":{}}', '{"data":{"requestId":null}}', '{"data":{"requestId":{"a":1}}}']) {
    assert.deepEqual(classify(asynchronous.reserve, 202, {}, body),
      { outcome: 'PENDING', reason: null, correlationId: null }, body);
  }
});

test('accepted is decided by the body when the configuration says so, and the request already carries its ID', () => {
  assert.deepEqual(classify(asynchronous.deposit, 200, {}, '{"accepted":true}'),
    { outcome: 'PENDING', reason: null, correlationId: null });
  assert.equal(classify(asynchronous.deposit, 200, {}, '{"accepted":false}').outcome, 'TECHNICAL_ERROR');
});

test('a hybrid API mixes final and pending answers', () => {
  assert.equal(classify(hybrid.reserve, 202, {}, '{"requestId":"q-1"}').outcome, 'PENDING');
  assert.deepEqual(classify(hybrid.reserve, 409, {}, '{"code":"SPACE_ALREADY_RESERVED"}'),
    { outcome: 'REJECTED', reason: 'SPACE_TAKEN', correlationId: null });
  assert.equal(classify(hybrid.deposit, 200, {}, '').outcome, 'SUCCESS');
});

test('an overloaded or missing answer is never pending', () => {
  assert.equal(classify(hybrid.reserve, 503, {}, '{"requestId":"q-1"}').outcome, 'CAPACITY_ERROR');
  assert.equal(classify(hybrid.reserve, 0, {}, null).outcome, 'UNKNOWN');
});
