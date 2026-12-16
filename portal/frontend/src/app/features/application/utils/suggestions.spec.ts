import { fieldsIn, listsIn } from './answer-fields';
import { JsonValue } from './json-document';
import {
  hasLiteralText,
  hidesValue,
  looksSecret,
  maskedJson,
  maskedUrl,
  suggestField,
  suggestForSeedRequest,
  withoutSecrets,
} from './suggestions';

describe('suggestions', () => {
  const request = (body: JsonValue) =>
    Object.fromEntries(
      [...suggestForSeedRequest(fieldsIn(body))].map(([pointer, { value }]) => [pointer, value]),
    );

  it('suggests fields of the answer by their name or by their type', () => {
    const answer = {
      window: { isOpen: true, day: '2026-12-17', fee: 10 },
      loginValidUntil: '2026-12-16T12:00:00Z',
    };

    expect(suggestField('open', fieldsIn(answer))?.value).toBe('/window/isOpen');
    expect(suggestField('date', fieldsIn(answer))).toEqual({
      value: '/window/day',
      reason: 'the only date outside the lists',
    });
    expect(suggestField('credentialsExpireAt', fieldsIn(answer))?.value).toBe('/loginValidUntil');
    expect(
      suggestField('users', listsIn({ accounts: [{ id: 1 }], slots: [{ id: 1 }] }))?.value,
    ).toBe('/accounts');
  });

  it('suggests nothing when two fields fit', () => {
    expect(suggestField('price', fieldsIn({ dayPrice: 10, nightPrice: 12 }))).toBeNull();
    expect(
      suggestField('date', fieldsIn({ first: '2026-12-17', second: '2026-12-18' })),
    ).toBeNull();
    expect(request({ offset: 0, skip: 0 })).toEqual({});
  });

  it('suggests nothing when the name fits but the type does not', () => {
    expect(suggestField('initialBalance', fieldsIn({ balance: '100' }))).toBeNull();
    expect(request({ offset: 'zero' })).toEqual({});
  });

  it('never guesses the unit of an amount', () => {
    expect(
      request({
        batch: 'b',
        page: { from: 0, size: 50, of: 50 },
        openingCents: 10000,
        balance: 100,
        currency: 'USD',
        slots: 80,
        until: '2026-12-16T11:15:00Z',
      }),
    ).toEqual({
      '/batch': 'batch.id',
      '/page/from': 'seed.offset',
      '/page/size': 'seed.count',
      '/page/of': 'seed.totalUsers',
      '/currency': 'money.currency',
      '/slots': 'seed.requiredSpaces',
      '/until': 'seed.credentialsValidUntil',
    });
  });

  it('recognises secrets and does not repeat them', () => {
    expect(looksSecret('/auth/API_Key')).toBe(true);
    expect(looksSecret('/client_secret')).toBe(true);
    expect(looksSecret('/ticketNumber')).toBe(false);
    expect(withoutSecrets(fieldsIn({ id: 1, accessToken: 'abc', code: 'xyz' }), ['/code'])).toEqual(
      [
        { pointer: '/id', value: 1 },
        { pointer: '/accessToken', value: '•••' },
        { pointer: '/code', value: '•••' },
      ],
    );
  });

  it('hides secrets and logins, but not ordinary fields', () => {
    expect(hidesValue('/apiToken')).toBe(true);
    expect(hidesValue('/users/0/sessionId')).toBe(true);
    expect(hidesValue('/password')).toBe(true);
    expect(hidesValue('/batch')).toBe(false);
    expect(hidesValue('/page/size')).toBe(false);
  });

  it('masks the values of secret fields and keeps every other character of the text', () => {
    const text =
      '{ "batch": "b", "apiToken": "abc\\"def", "big": 12345678901234567890, "n": {"jwt": 5} }';

    expect(maskedJson(text)).toBe(
      '{ "batch": "b", "apiToken": "•••", "big": 12345678901234567890, "n": {"jwt": "•••"} }',
    );
    expect(maskedJson('not json "token": x')).toBe('not json "token": x');
  });

  it('recognises unconventional and nested credential names', () => {
    expect(looksSecret('/accessKey')).toBe(true);
    expect(looksSecret('/access_key')).toBe(true);
    expect(looksSecret('/AWS-Secret-Access-Key')).toBe(true);
    expect(looksSecret('/privateKey')).toBe(true);
    expect(looksSecret('/auth/value')).toBe(true);
    expect(looksSecret('/credentials/0/value')).toBe(true);
    expect(looksSecret('/authorization/scheme')).toBe(true);
    expect(looksSecret('/authKey')).toBe(true);
    // Not secrets: an author, a key of a space, the value of a booking.
    expect(looksSecret('/author')).toBe(false);
    expect(looksSecret('/authorName')).toBe(false);
    expect(looksSecret('/spaceKey')).toBe(false);
    expect(looksSecret('/booking/value')).toBe(false);
  });

  it('masks nested credentials without changing anything else', () => {
    const text =
      '{"auth":{"type":"key","value":"s3cr3t"},"access_key":"AK-1","list":[{"credentials":{"user":"u","pw":"p"}},7],"big":12345678901234567890}';
    expect(maskedJson(text)).toBe(
      '{"auth":{"type":"•••","value":"•••"},"access_key":"•••","list":[{"credentials":{"user":"•••","pw":"•••"}},7],"big":12345678901234567890}',
    );
  });

  it('masks URL parameters that look like secrets', () => {
    expect(maskedUrl('http://h/v2/lots?day=2026-12-17&access_key=AK-1&api_token=x')).toBe(
      'http://h/v2/lots?day=2026-12-17&access_key=•••&api_token=•••',
    );
    expect(maskedUrl('http://h/v2/lots/12')).toBe('http://h/v2/lots/12');
  });

  it('finds literal text beside placeholders', () => {
    expect(hasLiteralText('{{batch.id}}')).toBe(false);
    expect(hasLiteralText('Bearer {{user.data.token}}')).toBe(false);
    expect(hasLiteralText('{{batch.id}}-{{operation.uuid}}')).toBe(false);
    expect(hasLiteralText('{{batch.id}}:my-password')).toBe(true);
    expect(hasLiteralText('sk_live_123 {{batch.id}}')).toBe(true);
  });
});
