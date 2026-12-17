import { NormalizedSeed } from '../models/preview.model';
import { shortText } from './answer-fields';
import { getAt, isObject, JsonValue, parseForDisplay } from './json-document';

export interface Fact {
  name: string;
  value: string;
}

/** What Java has read from a pasted seed answer, in words. Empty when it could not read everything. */
export function understood(
  seed: NormalizedSeed | null,
  currency: string,
  decimals: number,
): { title: string; facts: Fact[] }[] {
  if (!seed || seed.problem !== null) {
    return [];
  }
  const user = parseForDisplay(seed.user ?? '');
  const space = parseForDisplay(seed.space ?? '');
  const booking = parseForDisplay(seed.booking ?? '');
  const money = (value: JsonValue | undefined) => `${currency} ${majorUnits(value, decimals)}`;
  const headers = Object.entries(objectOrEmpty(getAt(user, ['headers'])));
  const expiry = plain(getAt(booking, ['credentialsExpireAt']));
  return [
    {
      title: 'First user',
      facts: [
        { name: 'User ID', value: plain(getAt(user, ['userId'])) },
        { name: 'Opening balance', value: money(getAt(user, ['initialBalanceMinor'])) },
        {
          name: 'Login',
          value:
            headers
              .map(([name, value]) => `${name}: ${plain(value).replace('[REDACTED]', '•••')}`)
              .join(', ') || 'None',
        },
        ...further(user, 'initialBalance'),
      ],
    },
    {
      title: 'First parking space',
      facts: [
        { name: 'Space ID', value: shortText(getAt(space, ['spaceId'])) },
        { name: 'Space number', value: plain(getAt(space, ['number'])) },
        ...further(space),
      ],
    },
    {
      title: 'Booking',
      facts: [
        { name: 'Open', value: getAt(booking, ['open']) === true ? 'Yes' : 'No' },
        { name: 'Date', value: plain(getAt(booking, ['date'])) },
        { name: 'Price', value: money(getAt(booking, ['priceMinor'])) },
        ...(expiry === '' ? [] : [{ name: 'Logins are valid until', value: expiry }]),
      ],
    },
  ];
}

function further(item: JsonValue | undefined, known = ''): Fact[] {
  return Object.entries(objectOrEmpty(getAt(item, ['data'])))
    .filter(([name]) => name !== known)
    .map(([name, value]) => ({ name, value: shortText(value) }));
}

function objectOrEmpty(value: JsonValue | undefined) {
  return isObject(value) ? value : {};
}

function plain(value: JsonValue | undefined): string {
  return value === undefined ? '' : String(value);
}

/** "1000" with two digits is "10.00". Works on the digits, so nothing is rounded. */
function majorUnits(minor: JsonValue | undefined, decimals: number): string {
  const text = plain(minor);
  if (decimals === 0) {
    return text;
  }
  const digits = text.replace('-', '').padStart(decimals + 1, '0');
  const sign = text.startsWith('-') ? '-' : '';
  return `${sign}${digits.slice(0, -decimals)}.${digits.slice(-decimals)}`;
}
