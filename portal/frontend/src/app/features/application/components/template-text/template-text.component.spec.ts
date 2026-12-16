import { TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatMenuHarness } from '@angular/material/menu/testing';
import { TemplateTextComponent } from './template-text.component';

describe('TemplateTextComponent', () => {
  it('inserts a value at the cursor, and typing goes on behind it', async () => {
    const fixture = TestBed.createComponent(TemplateTextComponent);
    fixture.componentRef.setInput('value', '/lots//claim');
    fixture.componentRef.setInput('label', 'Path');
    fixture.componentRef.setInput('variables', [{ name: 'space.spaceId', sample: '12' }]);
    fixture.componentInstance.valueChange.subscribe((text) =>
      fixture.componentRef.setInput('value', text),
    );
    fixture.detectChanges();
    const field = (fixture.nativeElement as HTMLElement).querySelector('input')!;
    field.setSelectionRange(6, 6);

    const menu = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatMenuHarness);
    await menu.open();
    await menu.clickItem({ text: /Space ID/ });

    expect(field.value).toBe('/lots/{{space.spaceId}}/claim');
    expect(document.activeElement).toBe(field);
    expect(field.selectionStart).toBe('/lots/{{space.spaceId}}'.length);
  });
});
