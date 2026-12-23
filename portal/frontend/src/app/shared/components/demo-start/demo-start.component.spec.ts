import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { demoAvailability } from '~/shared/testing/demo-availability';
import { DemoStartComponent } from './demo-start.component';

describe('DemoStartComponent', () => {
  function show(applicationId: string, available = true): HTMLElement {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(DemoStartComponent);
    fixture.componentRef.setInput('applicationId', applicationId);
    TestBed.inject(HttpTestingController).expectOne('/api/demo').flush(demoAvailability(available));
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it.each(['demo-async', 'demo-hybrid'])('shows how to start the application of %s', (id) => {
    const element = show(id);

    expect(element.textContent).toContain('does not start by itself');
    expect(element.querySelector('pre')!.textContent).toBe(`start ${id}`);
  });

  it.each(['demo', 'team-x'])('says nothing about %s', (id) => {
    expect(show(id).textContent.trim()).toBe('');
  });

  it('says nothing when the portal offers no demo', () => {
    expect(show('demo-async', false).textContent.trim()).toBe('');
  });
});
