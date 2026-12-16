import {
  getAt,
  hasInexactNumber,
  leavesIn,
  parseForDisplay,
  pathOf,
  removeAt,
  renameAt,
  setAt,
  toPointer,
} from './json-document';

describe('json-document', () => {
  const root = { a: { unknown: 1, b: [{ c: 'x' }, { c: 'y' }] }, z: true };

  it('changes one value and keeps everything else and its order', () => {
    const changed = setAt(root, ['a', 'b', '1', 'c'], 'new');

    expect(JSON.stringify(changed)).toBe(
      '{"a":{"unknown":1,"b":[{"c":"x"},{"c":"new"}]},"z":true}',
    );
    expect(getAt(root, ['a', 'b', '1', 'c'])).toBe('y');
  });

  it('creates missing groups', () => {
    expect(setAt({}, ['managementPaths', 'seed'], '/s')).toEqual({
      managementPaths: { seed: '/s' },
    });
  });

  it('removes a value, and empty groups only when asked', () => {
    expect(removeAt({ a: { b: 1 }, c: 2 }, ['a', 'b'])).toEqual({ a: {}, c: 2 });
    expect(removeAt({ a: { b: 1 }, c: 2 }, ['a', 'b'], true)).toEqual({ c: 2 });
    expect(removeAt(root, ['a', 'b', '0'])).toEqual({
      a: { unknown: 1, b: [{ c: 'y' }] },
      z: true,
    });
    expect(removeAt(root, ['missing', 'x'])).toBe(root);
  });

  it('renames a field at its place', () => {
    expect(JSON.stringify(renameAt({ a: 1, b: 2, c: 3 }, ['b'], 'd'))).toBe('{"a":1,"d":2,"c":3}');
  });

  it('finds every single value, also in lists, and no empty groups', () => {
    expect(leavesIn({ a: [1, { b: null }], c: {}, d: 'x' })).toEqual([
      { path: ['a', '0'], value: 1 },
      { path: ['a', '1', 'b'], value: null },
      { path: ['d'], value: 'x' },
    ]);
  });

  it('writes and reads pointers with special characters', () => {
    expect(toPointer(['a/b', '~c', '0'])).toBe('/a~1b/~0c/0');
    expect(pathOf('/a~1b/~0c/0')).toEqual(['a/b', '~c', '0']);
    expect(pathOf('')).toEqual([]);
  });

  it('finds numbers that a browser would round, but not in texts', () => {
    expect(hasInexactNumber('{"id":9007199254740993}')).toBe(true);
    expect(hasInexactNumber('{"id":"9007199254740993","n":10.00,"m":-12}')).toBe(false);
    expect(hasInexactNumber('{"n":0.12345678901234567890}')).toBe(true);
    expect(hasInexactNumber('{"n":1e2,"m":0.10}')).toBe(false);
    expect(parseForDisplay('{"id":9007199254740993,"n":1}')).toEqual({
      id: '9007199254740993',
      n: 1,
    });
    expect(parseForDisplay('{')).toBeUndefined();
  });
});
