import {
  originOf,
  readMapping,
  seedField,
  standardMapping,
  toResponse,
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

  it('keeps a mapping when it is read and written', () => {
    expect(toResponse(readMapping(CUSTOM))).toEqual(CUSTOM);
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
