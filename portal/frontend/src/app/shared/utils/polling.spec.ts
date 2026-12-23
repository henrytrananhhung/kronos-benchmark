import { Observable, of, Subject, throwError } from 'rxjs';
import { poll } from './polling';

describe('poll', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  /** Counts the questions and collects the answers. */
  function follow<T>(ask: () => Observable<T>, options?: Parameters<typeof poll>[2]) {
    const seen = { questions: 0, answers: [] as T[] };
    const polling = poll(
      1_000,
      () => {
        seen.questions++;
        return ask();
      },
      options,
    ).subscribe((answer) => seen.answers.push(answer));
    return { seen, polling };
  }

  it('asks at once, then once in every interval, and stops with its subscriber', () => {
    const { seen, polling } = follow(() => of('answer'));

    vi.advanceTimersByTime(0);
    expect(seen.questions).toBe(1);
    vi.advanceTimersByTime(2_999);
    expect(seen.questions).toBe(3);
    polling.unsubscribe();
    vi.advanceTimersByTime(5_000);
    expect(seen).toEqual({ questions: 3, answers: ['answer', 'answer', 'answer'] });
  });

  it('asks nothing while an answer is open', () => {
    const open = new Subject<string>();
    const { seen, polling } = follow(() => open);

    vi.advanceTimersByTime(3_500);
    expect(seen.questions).toBe(1);
    open.next('late');
    open.complete();
    vi.advanceTimersByTime(1_000);
    expect(seen).toEqual({ questions: 2, answers: ['late'] });
    polling.unsubscribe();
  });

  it('asks again after a failure', () => {
    let failing = true;
    const { seen, polling } = follow(() => (failing ? throwError(() => 'offline') : of('back')));

    vi.advanceTimersByTime(0);
    failing = false;
    vi.advanceTimersByTime(1_000);
    expect(seen).toEqual({ questions: 2, answers: ['back'] });
    polling.unsubscribe();
  });

  it('waits before the first question, and leaves out turns without a reason to ask', () => {
    let wanted = false;
    const { seen, polling } = follow(() => of('answer'), { first: 1_000, when: () => wanted });

    vi.advanceTimersByTime(1_999);
    expect(seen.questions).toBe(0);
    wanted = true;
    vi.advanceTimersByTime(1);
    expect(seen.questions).toBe(1);
    polling.unsubscribe();
  });
});
