import { fieldName, fieldsIn, firstItem, listsIn, pointerFrom, shortText } from './answer-fields';
import { JsonValue } from './json-document';

describe('answer-fields', () => {
  const answer: JsonValue = {
    window: { day: '2026-12-17' },
    accounts: [{ id: 1, car_id: 7 }, { id: 2 }],
  };

  it('offers single values and lists', () => {
    expect(fieldsIn(answer)).toEqual([
      { pointer: '/window/day', value: '2026-12-17' },
      { pointer: '/accounts/0/id', value: 1 },
      { pointer: '/accounts/0/car_id', value: 7 },
    ]);
    expect(listsIn(answer).map((list) => list.pointer)).toEqual(['/accounts']);
    expect(fieldsIn(firstItem(answer, '/accounts')).map((field) => field.pointer)).toEqual([
      '/id',
      '/car_id',
    ]);
    expect(listsIn([1, 2])[0].pointer).toBe('');
  });

  it.each([
    ['/window/day', 'window.day'],
    ['/a.b/c', '/a.b/c'],
    ['', ''],
  ])('shows the pointer %s as %s and reads it back', (pointer, name) => {
    expect(fieldName(pointer)).toBe(name);
    expect(pointerFrom(name)).toBe(pointer);
  });

  it('accepts other spellings', () => {
    expect(pointerFrom(' data.lots[0].ref ')).toBe('/data/lots/0/ref');
    expect(pointerFrom('/data/lots')).toBe('/data/lots');
  });

  it('shortens values', () => {
    expect(shortText([1, 2])).toBe('list with 2 items');
    expect(shortText('x'.repeat(80))).toHaveLength(58);
  });
});
