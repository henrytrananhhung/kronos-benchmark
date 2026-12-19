import { TestBed } from '@angular/core/testing';
import { AppIdentityComponent } from './app-identity.component';

describe('AppIdentityComponent', () => {
  function show(
    id: string | null,
    baseUrl: string | null,
    name: string | null = null,
  ): HTMLElement {
    const fixture = TestBed.createComponent(AppIdentityComponent);
    fixture.componentRef.setInput('applicationId', id);
    fixture.componentRef.setInput('baseUrl', baseUrl);
    fixture.componentRef.setInput('name', name);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows the application ID in bold with the address underneath', () => {
    const element = show('parking-a', 'http://parking:8080', 'Parking A');

    expect(element.querySelector('strong')?.textContent).toBe('parking-a');
    expect(element.querySelector('.address code')?.textContent).toBe('http://parking:8080');
    expect(element.textContent).toContain('Parking A');
  });

  it('does not repeat a name that equals the ID, and says when the address is missing', () => {
    const element = show('parking-a', null, 'parking-a');

    expect(element.textContent).not.toContain('·');
    expect(element.textContent).toContain('No address');
  });
});
