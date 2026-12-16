import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { LoginChoiceComponent, LoginHeader } from './login-choice.component';

describe('LoginChoiceComponent', () => {
  let fixture: ComponentFixture<LoginChoiceComponent>;
  let chosen: LoginHeader[];

  function show(token: string) {
    fixture = TestBed.createComponent(LoginChoiceComponent);
    fixture.componentRef.setInput('fields', [
      { pointer: '/id', value: 1 },
      { pointer: '/auth/token', value: token },
    ]);
    chosen = [];
    fixture.componentInstance.chosen.subscribe((login) => chosen.push(login));
    return TestbedHarnessEnvironment.loader(fixture);
  }

  it('needs an answer before the login can be used', async () => {
    const loader = show('abc');
    const use = await loader.getHarness(MatButtonHarness);
    expect(await use.isDisabled()).toBe(true);

    await (await loader.getHarness(MatSelectHarness)).clickOptions({ text: 'Own header' });
    expect(await use.isDisabled()).toBe(true);
    await (
      await loader.getHarness(MatInputHarness.with({ placeholder: 'X-Session-Token' }))
    ).setValue('X-Login');
    await use.click();

    expect(chosen).toEqual([{ name: 'X-Login', path: '/auth/token', prefix: '' }]);
  });

  it.each([
    ['abc', 'Bearer '],
    ['Bearer abc', ''],
  ])('sends "Bearer" exactly once for the login "%s"', async (token, prefix) => {
    const loader = show(token);
    await (await loader.getHarness(MatSelectHarness)).clickOptions({ text: /Bearer/ });
    await (await loader.getHarness(MatButtonHarness)).click();

    expect(chosen).toEqual([{ name: 'Authorization', path: '/auth/token', prefix }]);
  });

  it('puts a space after another text', async () => {
    const loader = show('abc');
    await (await loader.getHarness(MatSelectHarness)).clickOptions({ text: /another text/ });
    await (
      await loader.getHarness(MatInputHarness.with({ placeholder: 'Basic' }))
    ).setValue('Token');
    await (await loader.getHarness(MatButtonHarness)).click();

    expect(chosen[0].prefix).toBe('Token ');
  });
});
