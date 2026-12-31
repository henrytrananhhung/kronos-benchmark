import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { GuideSectionId } from '~/shared/utils/guide-sections';
import { PanelState, SetupPanelComponent } from './setup-panel.component';

@Component({
  imports: [SetupPanelComponent],
  template: `<kronos-setup-panel
    heading="Amounts"
    summary="10 means USD 10"
    [state]="state()"
    [stateLabel]="label()"
    [expanded]="expanded()"
    [guide]="guide()"
    (toggled)="expanded.set(!expanded())"
    ><input aria-label="Inside"
  /></kronos-setup-panel>`,
})
class HostComponent {
  readonly state = signal<PanelState>('open');
  readonly label = signal('1 to do');
  readonly expanded = signal(false);
  readonly guide = signal<GuideSectionId | undefined>(undefined);
}

describe('SetupPanelComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let element: HTMLElement;
  const toggle = () => element.querySelector<HTMLButtonElement>('h3 button')!;

  beforeEach(() => {
    fixture = TestBed.createComponent(HostComponent);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  it('shows a summary and the state when closed, and the content only when open', () => {
    expect(toggle().getAttribute('aria-expanded')).toBe('false');
    expect(toggle().textContent).toContain('10 means USD 10');
    expect(toggle().textContent).toContain('1 to do');
    expect(toggle().textContent).toContain('Open');
    expect(element.querySelector('[aria-label="Inside"]')).toBeNull();

    toggle().click();
    fixture.detectChanges();

    expect(toggle().getAttribute('aria-expanded')).toBe('true');
    expect(toggle().textContent).not.toContain('10 means USD 10');
    expect(toggle().textContent).toContain('Close');
    const region = element.querySelector('[role="region"]')!;
    expect(toggle().getAttribute('aria-controls')).toBe(region.id);
    expect(region.querySelector('[aria-label="Inside"]')).not.toBeNull();
  });

  it('shows help beside the button, which opens the guide and not the section', () => {
    expect(element.querySelector('kronos-guide-link')).toBeNull();

    fixture.componentInstance.guide.set('formats');
    fixture.detectChanges();

    const help = element.querySelector<HTMLAnchorElement>('kronos-guide-link a')!;
    expect(help.getAttribute('href')).toBe('/my-app/guide/formats');
    expect(help.target).toBe('_blank');
    expect(toggle().contains(help)).toBe(false);
    expect(toggle().getAttribute('aria-expanded')).toBe('false');
  });

  it('offers to edit a complete section and gives help sections no state', () => {
    fixture.componentInstance.state.set('done');
    fixture.componentInstance.label.set('');
    fixture.detectChanges();
    expect(toggle().textContent).toContain('Complete');
    expect(toggle().textContent).toContain('Edit');

    fixture.componentInstance.state.set('info');
    fixture.detectChanges();
    expect(element.querySelector('.badge')).toBeNull();
    expect(toggle().textContent).toContain('Show');
  });
});
