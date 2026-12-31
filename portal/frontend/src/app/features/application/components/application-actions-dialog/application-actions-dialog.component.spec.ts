import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { summaryOf } from '~/shared/testing/application-summary';
import {
  ApplicationActionsData,
  ApplicationActionsDialogComponent,
} from './application-actions-dialog.component';

describe('ApplicationActionsDialogComponent', () => {
  let chosen: unknown[];

  function open(data: ApplicationActionsData): HTMLElement {
    chosen = [];
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: data },
        {
          provide: MatDialogRef,
          useValue: { _containerInstance: {}, close: (action: unknown) => chosen.push(action) },
        },
      ],
    });
    const fixture = TestBed.createComponent(ApplicationActionsDialogComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const titles = (element: HTMLElement) =>
    [...element.querySelectorAll('.title')].map((title) => title.textContent);

  it('shows everything that an administrator may do, with how it is now', () => {
    const element = open({
      application: summaryOf({
        monitoring: 'WAITING',
        target: {
          origin: 'https://team-x',
          status: 'APPROVED',
          approvedBy: 'admin@x',
          approvedAt: '2026-12-20T10:00:00Z',
        },
      }),
      administers: true,
      inCloud: true,
    });
    expect(titles(element)).toEqual([
      'Sharing',
      'Infrastructure monitoring',
      'Duplicate',
      'Export',
      'Approved target',
      'Delete the application',
    ]);
    expect(element.textContent).toContain('Shared with nobody.');
    expect(element.textContent).toContain('waits for the approval of an administrator');
    expect(element.textContent).toContain('Kronos may send load to https://team-x.');
  });

  it('leaves out what is not possible here or not allowed, with its heading', () => {
    const element = open({
      application: summaryOf({
        target: {
          origin: 'https://team-x',
          status: 'APPROVED',
          approvedBy: 'admin@x',
          approvedAt: '2026-12-20T10:00:00Z',
        },
      }),
      administers: false,
      inCloud: false,
    });
    expect(titles(element)).toEqual(['Duplicate', 'Export', 'Delete the application']);
    expect([...element.querySelectorAll('h3')].map((heading) => heading.textContent)).toEqual([
      'Configuration',
      'Delete',
    ]);
  });

  it('returns the choice and does nothing itself', () => {
    const element = open({ application: summaryOf(), administers: false, inCloud: true });
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'Share …')!
      .click();
    expect(chosen).toEqual(['share']);
  });
});
