import { MixPipe } from './mix.pipe';

describe('MixPipe', () => {
  const pipe = new MixPipe();

  it('writes the shares in the order of the operations', () => {
    expect(pipe.transform({ deposit: 10, spaces: 20, reserve: 70 })).toBe('70/20/10');
    expect(pipe.transform({ reserve: 0, spaces: 100, deposit: 0 })).toBe('0/100/0');
  });

  it('works with any number of operations', () => {
    expect(pipe.transform({ look: 60, book: 40 })).toBe('60/40');
    expect(pipe.transform({ look: 10, book: 40, refund: 30, transfer: 20 })).toBe('10/40/30/20');
  });
});
