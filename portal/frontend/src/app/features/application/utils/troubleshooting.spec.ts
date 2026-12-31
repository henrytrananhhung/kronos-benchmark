import { GUIDE_SECTIONS } from '~/shared/utils/guide-sections';
import { hintFor, PROBLEMS, STATUSES } from './troubleshooting';

describe('troubleshooting', () => {
  it('leads from every message to a section that exists', () => {
    const known = GUIDE_SECTIONS.map(({ id }) => id);

    for (const { message, section } of PROBLEMS.flatMap(({ entries }) => entries)) {
      expect(known, message).toContain(section);
    }
  });

  it.each([
    [200, '200 to 299'],
    [299, '200 to 299'],
    [302, '300 to 399'],
    [400, '400, 415, 422'],
    [422, '400, 415, 422'],
    [401, '401, 403'],
    [405, '404, 405'],
    [500, '500 and higher'],
    [599, '500 and higher'],
    [409, 'Another one, such as 409'],
    [0, 'Another one, such as 409'],
  ])('explains HTTP %i with the entry for %s', (status, entry) => {
    expect(hintFor(status)).toBe(STATUSES.find((one) => one.status === entry)!.hint);
  });
});
