import {
  originOf,
  readMapping,
  seedField,
  standardMapping,
  usagesIn,
  valueLabel,
  variableOf,
} from './kronos-values';

const CUSTOM = {
  credentialsExpireAt: '/loginValidUntil',
  booking: { open: '/window/isOpen', date: '/window/day', price: '/window/fee' },
  spaces: { items: '/slots', spaceId: '/ref', number: '/label' },
  users: {
    items: '/accounts',
    userId: '/id',
    headers: { Authorization: { path: '/accessToken', prefix: 'Bearer ' } },
    data: { vehicleId: '/car_id', initialBalance: '/balance' },
  },
};

describe('kronos-values', () => {
  it('names values and their origin', () => {
    expect(valueLabel('user.data.vehicleId')).toBe('Vehicle ID');
    expect(valueLabel('user.data.licensePlate')).toBe('licensePlate');
    expect(originOf('space.number')).toBe('seed');
    expect(originOf('operation.uuid')).toBe('kronos');
  });

  it('shows which field of the seed answer a value comes from', () => {
    const mapping = readMapping(CUSTOM);

    expect(seedField('user.data.vehicleId', mapping)).toBe('accounts[].car_id');
    expect(seedField('space.spaceId', mapping)).toBe('slots[].ref');
    expect(seedField('booking.date', mapping)).toBe('window.day');
    expect(seedField('operation.uuid', mapping)).toBeNull();
    expect(seedField('user.data.unknown', mapping)).toBeNull();
  });

  it('reads an unfinished mapping, where missing parts are empty', () => {
    const mapping = readMapping({ users: { items: '/accounts', headers: { 'X-Token': {} } } });

    expect(mapping.users.items).toBe('/accounts');
    expect(mapping.users.userId).toBe('');
    expect(mapping.users.headers).toEqual({ 'X-Token': { path: '', prefix: '' } });
    expect(mapping.booking).toEqual({ open: '', date: '', price: '' });
    expect(mapping.spaces.data).toEqual({});
  });

  it('knows the standard format and what the answer adds', () => {
    const mapping = standardMapping({
      users: [{ headers: { 'X-Token': 't' }, data: { plate: 'A', initialBalance: 1 } }],
    });

    expect(seedField('user.data.plate', mapping)).toBe('users[].data.plate');
    expect(Object.keys(mapping.users.headers)).toEqual(['X-Token']);
    expect(Object.keys(standardMapping(undefined).users.data)).toEqual(['initialBalance']);
  });

  it('recognises values in templates', () => {
    expect(variableOf('{{user.userId}}')).toBe('user.userId');
    expect(variableOf('Batch {{batch.id}}')).toBeNull();
    expect(variableOf(5)).toBeNull();
  });

  it('finds every use in the business requests', () => {
    const usages = usagesIn({
      operations: {
        reserve: {
          path: '/lots/{{space.spaceId}}',
          body: { car: { id: '{{user.data.vehicleId}}' } },
        },
        deposit: { path: '/d', body: { plates: ['{{user.userId}}'] } },
      },
    });

    expect(usages).toEqual([
      { variable: 'space.spaceId', operation: 'reserve', place: 'path' },
      { variable: 'user.data.vehicleId', operation: 'reserve', place: 'body: car.id' },
      { variable: 'user.userId', operation: 'deposit', place: 'body: plates.0' },
    ]);
  });
});
