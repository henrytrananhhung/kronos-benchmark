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
  type?: string | string[];
  enum?: string[];
  const?: string;
  anyOf?: Definition[];
  required?: string[];
  properties?: Record<string, Definition>;
  additionalProperties?: Definition;
  items?: Definition;
}

/** The types of JSON Schema in the words of the guide. */
const TYPES: Record<string, string> = {
  string: 'text',
  integer: 'whole number',
  number: 'number',
  boolean: 'true or false',
  array: 'list',
  object: 'object',
  null: 'null',
};

/** The words of the guide must not drift away from the published contract. */
describe('management fields', () => {
  const definitions = schema.$defs as unknown as Record<string, Definition>;
  const resolve = (definition: Definition): Definition =>
    definition.$ref ? definitions[definition.$ref.split('/').at(-1)!] : definition;

  /** What the schema says about the field, or undefined when it does not know it. */
  function find(
    message: Definition,
    name: string,
  ): { required: boolean; field: Definition } | undefined {
    let current = resolve(message);
    let found: { required: boolean; field: Definition } | undefined;
    for (const part of name.split('.')) {
      const key = part.replace('[]', '');
      const next = current.properties?.[key];
      if (!next) {
        return undefined;
      }
      found = { required: current.required?.includes(key) ?? false, field: next };
      current = resolve(next);
      if (part.endsWith('[]')) {
        current = resolve(current.items!);
      }
    }
    return found;
  }

  /** The type of a field in the words of the guide, such as "text, whole number or null". */
  function type(field: Definition): string {
    if (field.anyOf) {
      return field.anyOf.map((option) => type(option).replace(/ \(.*\)/, '')).join(' or ');
    }
    if (field.$ref === '#/$defs/Timestamp') {
      return 'time (ISO 8601)';
    }
    if (field.$ref === '#/$defs/Date') {
      return 'date (YYYY-MM-DD)';
    }
    const definition = resolve(field);
    if (definition.enum || definition.const) {
      return 'text';
    }
    const words = [definition.type!].flat().map((name) => TYPES[name]);
    if (definition.additionalProperties) {
      return `${words[0]} of ${type(definition.additionalProperties)}s`;
    }
    return words.join(', ').replace(/, ([^,]*)$/, ' or $1');
  }

  const page = (item: string): Definition => ({
    ...definitions['AuditPage'],
    properties: {
      ...definitions['AuditPage'].properties,
      items: { type: 'array', items: { $ref: `#/$defs/${item}` } },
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
    for (const { name, need, type: words } of fields) {
      const known = find(message, name);
      expect(known?.required, name).toBe(need === 'Required');
      expect(words, name).toBe(type(known!.field));
    }
  });

  it.each<[string, FieldDescription[], Definition]>([
    ['seed request', SEED_REQUEST, definitions['SeedRequest']],
    ['audit request', AUDIT_REQUEST, definitions['AuditRequest']],
    ['cleanup request', CLEANUP_REQUEST, definitions['CleanupRequest']],
  ])('names every field of the %s with its type', (_, fields, message) => {
    expect(fields.map(({ name }) => name).sort()).toEqual(Object.keys(message.properties!).sort());
    for (const { name, type: words } of fields) {
      expect(words, name).toBe(type(message.properties![name]));
    }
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

  it('says what to do without a space or an amount, and what an unknown reason means', () => {
    const meaning = (name: string) =>
      AUDIT_RESPONSES['operations'].find((field) => field.name === `items[].${name}`)!.meaning;

    for (const name of ['spaceId', 'amountMinor']) {
      expect(meaning(name), name).toMatch(/Leave it out .*null is refused/);
    }
    expect(meaning('reason')).toMatch(/counts as OTHER.* fails a check/);
  });
});
