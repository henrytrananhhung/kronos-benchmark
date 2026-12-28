import { TestBed } from '@angular/core/testing';
import { EMPTY, throwError } from 'rxjs';
import { routes } from '~/app.routes';
import { MainPagesPreloading } from './main-pages-preloading';

describe('MainPagesPreloading', () => {
  const strategy = () => TestBed.inject(MainPagesPreloading);

  it('loads the code of the other two tabs in advance, and of no other page', () => {
    const loaded: (string | undefined)[] = [];
    for (const route of routes) {
      strategy().preload(route, () => {
        loaded.push(route.path);
        return EMPTY;
      });
    }

    expect(loaded).toEqual(['run', 'reports']);
  });

  it('leaves a failure to the click, which asks again', () => {
    const problems: unknown[] = [];

    strategy()
      .preload({ data: { preload: true } }, () => throwError(() => new Error('offline')))
      .subscribe({ error: (problem: unknown) => problems.push(problem) });

    expect(problems).toEqual([]);
  });
});
