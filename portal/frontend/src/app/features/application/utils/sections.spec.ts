import { sectionOf } from './sections';

describe('sectionOf', () => {
  it.each([
    ['/seed/request/body', 1],
    ['/operations/spaces', 3],
    ['/operations/deposit/outcomes/0', 4],
    ['/application/baseUrl', 0],
    ['/operations', 0],
    ['', 0],
  ])('puts %s into part %i', (location, section) => {
    expect(sectionOf(location)).toBe(section);
  });
});
