import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AccessChangeRequest, AccessChangeResult } from '~/features/admin/models/admin.model';
import { ChangeOutcomesComponent } from './change-outcomes.component';

const AT = '2026-12-23T10:00:00Z';

describe('ChangeOutcomesComponent', () => {
  let fixture: ComponentFixture<ChangeOutcomesComponent>;

  function render(pending: AccessChangeRequest[], recent: AccessChangeResult[]): HTMLElement {
    fixture = TestBed.createComponent(ChangeOutcomesComponent);
    fixture.componentRef.setInput('pending', pending);
    fixture.componentRef.setInput('recent', recent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows nothing without changes', () => {
    expect(render([], []).textContent?.trim()).toBe('');
  });

  it('lists what waits for the monitor', () => {
    const element = render(
      [{ id: 'c1', actor: 'anna@x', requestedAt: AT, add: ['ben@x'], remove: ['carl@x'] }],
      [],
    );

    const waiting = element.querySelector('[aria-label="Changes waiting for the monitor"]');
    expect(waiting?.textContent).toContain('anna@x');
    expect(waiting?.textContent).toContain('add ben@x');
    expect(waiting?.textContent).toContain('remove carl@x');
  });

  it('says in words what happened to each address, and marks what failed', () => {
    const element = render(
      [],
      [
        {
          id: 'c1',
          finishedAt: AT,
          outcomes: [
            { email: 'ben@x', kind: 'ADDED' },
            { email: 'anna@x', kind: 'IS_ADMIN' },
            { email: 'zed@y', kind: 'DOMAIN_NOT_ALLOWED' },
            { email: 'grp@x', kind: 'OUTSIDE_KRONOS' },
            { email: 'gus@x', kind: 'REFUSED', reason: 'User gus@x does not exist.' },
          ],
        },
      ],
    );

    const items = [...element.querySelectorAll('li')];
    const of = (email: string) => items.find((item) => item.textContent?.includes(email))!;
    expect(of('ben@x').textContent).toContain('✓');
    expect(of('ben@x').textContent).toContain('IAP can take 2 to 7 minutes');
    expect(of('anna@x').classList).toContain('failed');
    expect(of('anna@x').textContent).toContain('set in the deployment configuration');
    expect(of('zed@y').textContent).toContain('Not in a domain allowed');
    expect(of('grp@x').classList).not.toContain('failed');
    expect(of('gus@x').textContent).toContain('(User gus@x does not exist.)');
  });

  it('explains a change the monitor did not apply', () => {
    const element = render([], [{ id: 'c1', finishedAt: AT, refusal: 'EXPIRED', outcomes: [] }]);

    expect(element.textContent).toContain('more than ten minutes after it was made');
  });
});
