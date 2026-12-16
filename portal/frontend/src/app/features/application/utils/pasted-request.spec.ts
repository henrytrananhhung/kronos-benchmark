import { JsonObject } from './json-document';
import {
  applyDecisions,
  describeValue,
  keepDecisions,
  NOT_KEPT,
  readRequest,
  safeToKeep,
  valuesIn,
} from './pasted-request';

const BODY: JsonObject = {
  batch: 'demo-1',
  page: { from: 0, 'a/b': 1.5 },
  tags: ['x', true, null],
  empty: {},
};

describe('pasted-request', () => {
  it('explains why a text cannot be used', () => {
    expect(readRequest('  ')).toEqual({ body: null, problem: null });
    expect(readRequest('{"a":').problem).toContain('not valid JSON');
    expect(readRequest('[1]').problem).toContain('has to be an object');
    expect(readRequest('{"a":1}')).toEqual({ body: { a: 1 }, problem: null });
  });

  it('refuses a number that the browser would change', () => {
    expect(readRequest('{"id":12345678901234567890}')).toMatchObject({ body: null });
    expect(readRequest('{"id":12345678901234567890}').problem).toContain('round');
    expect(readRequest('{"id":"12345678901234567890"}').problem).toBeNull();
  });

  it('asks about every value, also inside groups and lists', () => {
    expect(valuesIn(BODY).map(({ pointer }) => pointer)).toEqual([
      '/batch',
      '/page/from',
      '/page/a~1b',
      '/tags/0',
      '/tags/1',
      '/tags/2',
    ]);
  });

  it('changes only decided values and keeps types, order and empty groups', () => {
    const body = applyDecisions(BODY, { '/page/from': '{{seed.offset}}', '/tags/1': true });

    expect(JSON.stringify(body)).toBe(
      '{"batch":"demo-1","page":{"from":"{{seed.offset}}","a/b":1.5},"tags":["x",true,null],"empty":{}}',
    );
  });

  it('ignores decisions about values that are no longer there', () => {
    expect(applyDecisions({ a: 1 }, { '/b': 2 })).toEqual({ a: 1 });
  });

  it('keeps connected values after the text has changed, but no fixed value that is different now', () => {
    const decisions = { '/a': '{{batch.id}}', '/b': 'old', '/c': 3, '/gone': '{{batch.id}}' };

    expect(keepDecisions({ a: 'other', b: 'new', c: 3 }, decisions)).toEqual({
      '/a': '{{batch.id}}',
      '/c': 3,
    });
  });

  it('keeps a draft without the values of secrets, and only decisions that hold no secret', () => {
    const kept = safeToKeep({
      text: '{"batch":"demo","auth":{"apiToken":"t-1"},"count":5}',
      decisions: {
        '/batch': '{{batch.id}}',
        '/auth/apiToken': 't-1',
        '/count': '{{seed.count}}',
      },
    });

    expect(JSON.parse(kept!.text)).toEqual({
      batch: 'demo',
      auth: { apiToken: NOT_KEPT },
      count: 5,
    });
    expect(kept!.decisions).toEqual({ '/batch': '{{batch.id}}', '/count': '{{seed.count}}' });
    expect(safeToKeep({ text: '{"a":', decisions: {} })).toBeNull();
  });

  it('keeps a decision for a secret field when it names a Kronos value', () => {
    const kept = safeToKeep({
      text: '{"apiToken":"t-1"}',
      decisions: { '/apiToken': '{{batch.id}}' },
    });

    expect(kept!.decisions).toEqual({ '/apiToken': '{{batch.id}}' });
  });

  it('describes a decided value in words, without repeating a fixed secret', () => {
    const variables = [{ name: 'batch.id', sample: '"run-1"' }];

    expect(describeValue('/batch', '{{batch.id}}', variables)).toEqual({
      label: 'Test batch ID',
      example: '"run-1"',
      kind: 'kronos',
    });
    expect(describeValue('/apiToken', 'fixed-secret', variables)).toEqual({
      label: 'Always the same',
      example: '•••',
      kind: 'fixed',
    });
    expect(describeValue('/currency', 'USD', variables).example).toContain('USD');
    expect(describeValue('/note', 'run {{batch.id}}', variables).kind).toBe('text');
  });

  it('drops a decision for a secret field that mixes a Kronos value with literal text', () => {
    const kept = safeToKeep({
      text: '{"apiToken":"t-1","auth":{"value":"v-1"},"accessKey":"a-1","note":"n"}',
      decisions: {
        '/apiToken': '{{batch.id}}:real-password',
        '/auth/value': 'Bearer {{batch.id}}',
        '/accessKey': 'AK-{{batch.id}}-secret',
        '/note': 'Batch {{batch.id}}',
      },
    });

    expect(kept?.decisions).toEqual({
      '/auth/value': 'Bearer {{batch.id}}',
      '/note': 'Batch {{batch.id}}',
    });
    expect(kept?.text).not.toContain('v-1');
    expect(kept?.text).not.toContain('a-1');
  });

  it('keeps the request line of a business request without secret URL parameters', () => {
    const kept = safeToKeep({
      line: 'GET http://h:9000/v2/lots?day=2026-12-17&access_key=AK-1',
      text: '',
      decisions: { '?day': '{{booking.date}}', '?access_key': 'AK-1' },
    });

    expect(kept?.line).not.toContain('AK-1');
    expect(kept?.line).toContain('day=2026-12-17');
    expect(kept?.text).toBe('');
    expect(kept?.decisions).toEqual({ '?day': '{{booking.date}}' });
  });
});
