import schema from '../../../../../../../contract/schemas/management-api.schema.json';
import { FieldDescription } from '../models/field-description.model';
import {
  AUDIT_REQUEST,
  AUDIT_RESPONSES,
  CLEANUP_REQUEST,
  CLEANUP_RESPONSE,
  SEED_REQUEST,
  SEED_RESPONSE,
} from './management-fields';

interface Definition {
  $ref?: string;
  required?: string[];
  properties?: Record<string, Definition>;
  items?: Definition;
}

/** The words of the guide must not drift away from the published contract. */
describe('management fields', () => {
  const definitions = schema.$defs as unknown as Record<string, Definition>;
  const resolve = (definition: Definition): Definition =>
    definition.$ref ? definitions[definition.$ref.split('/').at(-1)!] : definition;

  /** Whether the schema requires the field, or undefined when it does not know it. */
  function required(message: Definition, name: string): boolean | undefined {
    let current = resolve(message);
    let needed: boolean | undefined;
    for (const part of name.split('.')) {
      const key = part.replace('[]', '');
      const next = current.properties?.[key];
      if (!next) {
        return undefined;
      }
      needed = current.required?.includes(key) ?? false;
      current = resolve(next);
      if (part.endsWith('[]')) {
        current = resolve(current.items!);
      }
    }
    return needed;
  }

  const page = (item: string): Definition => ({
    ...definitions['AuditPage'],
    properties: {
      ...definitions['AuditPage'].properties,
      items: { items: { $ref: `#/$defs/${item}` } },
    },
  });

  it.each<[string, FieldDescription[], Definition]>([
    ['seed response', SEED_RESPONSE, definitions['SeedResponse']],
    ['audit status', AUDIT_RESPONSES['status'], definitions['AuditStatus']],
    ['audit reservations', AUDIT_RESPONSES['reservations'], page('AuditReservation')],
    ['audit charges', AUDIT_RESPONSES['charges'], page('AuditCharge')],
    ['audit accounts', AUDIT_RESPONSES['accounts'], page('AuditAccount')],
    ['audit operations', AUDIT_RESPONSES['operations'], page('AuditOperation')],
    ['cleanup response', CLEANUP_RESPONSE, definitions['CleanupResponse']],
  ])('describes the %s as the contract does', (_, fields, message) => {
    for (const { name, need } of fields) {
      expect(required(message, name), name).toBe(need === 'Required');
    }
  });

  it.each<[string, FieldDescription[], Definition]>([
    ['seed request', SEED_REQUEST, definitions['SeedRequest']],
    ['audit request', AUDIT_REQUEST, definitions['AuditRequest']],
    ['cleanup request', CLEANUP_REQUEST, definitions['CleanupRequest']],
  ])('names every field of the %s', (_, fields, message) => {
    expect(fields.map(({ name }) => name).sort()).toEqual(Object.keys(message.properties!).sort());
  });

  it('names every field of each record of the audit', () => {
    const names = (section: string) =>
      AUDIT_RESPONSES[section]
        .filter(({ name }) => name.startsWith('items[].'))
        .map(({ name }) => name.replace('items[].', ''))
        .sort();
    const known = (item: string) => Object.keys(definitions[item].properties!).sort();

    expect(names('reservations')).toEqual(known('AuditReservation'));
    expect(names('charges')).toEqual(known('AuditCharge'));
    expect(names('accounts')).toEqual(known('AuditAccount'));
    expect(names('operations')).toEqual(known('AuditOperation'));
  });
});
