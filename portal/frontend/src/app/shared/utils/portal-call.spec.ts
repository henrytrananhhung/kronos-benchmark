import { HttpErrorResponse } from '@angular/common/http';
import { Subject } from 'rxjs';
import { PortalCall } from './portal-call';

describe('PortalCall', () => {
  it('is busy until the answer is there', () => {
    const call = new PortalCall();
    const answers = new Subject<string>();
    const got: string[] = [];
    call.send(answers, (answer) => got.push(answer));
    expect(call.busy()).toBe(true);
    answers.next('saved');
    expect(call.busy()).toBe(false);
    expect(got).toEqual(['saved']);
  });

  it('keeps the reason of a failure until the next call', () => {
    const call = new PortalCall();
    const failing = new Subject<string>();
    call.send(failing, () => expect.unreachable());
    failing.error(
      new HttpErrorResponse({ status: 409, error: { code: 'CHANGED', message: 'Changed.' } }),
    );
    expect(call.busy()).toBe(false);
    expect(call.error()).toEqual({ code: 'CHANGED', message: 'Changed.', issues: [] });
    call.send(new Subject<string>(), () => undefined);
    expect(call.error()).toBeNull();
  });
});
