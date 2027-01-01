import { TestBed } from '@angular/core/testing';
import { wordsOf } from '~/shared/testing/text';
import { SectionNavigationComponent } from './section-navigation.component';

describe('SectionNavigationComponent', () => {
  function show(workloads: string[]) {
    const fixture = TestBed.createComponent(SectionNavigationComponent);
    const chosen: string[] = [];
    fixture.componentInstance.jump.subscribe((id) => chosen.push(id));
    fixture.componentRef.setInput('workloads', workloads);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const parts = [...element.querySelectorAll('.part')].map((part) =>
      [...part.querySelectorAll('button')].map(wordsOf),
    );
    const click = (label: string) =>
      [...element.querySelectorAll('button')].find((one) => wordsOf(one) === label)!.click();
    return { parts, chosen, click };
  }

  it('leads to the sections of a single workload', () => {
    const { parts, chosen, click } = show(['sustained-1']);

    expect(parts).toEqual([
      ['Summary'],
      ['Functional Evaluation', 'Business correctness', 'Evidence', 'Not verified'],
      [
        'Non-functional Evaluation',
        'Workload delivery',
        'Performance',
        'Infrastructure',
        'Load generator',
      ],
      ['Appendix'],
    ]);
    click('Load generator');
    click('Non-functional Evaluation');
    expect(chosen).toEqual(['generator-sustained-1', 'non-functional']);
  });

  it('leads to each workload in every part when there are several', () => {
    const { parts, chosen, click } = show(['race', 'sustained-1']);

    expect(parts).toEqual([
      ['Summary'],
      ['Functional Evaluation', 'race', 'sustained-1', 'Not verified'],
      ['Non-functional Evaluation', 'race', 'sustained-1'],
      ['Appendix', 'race', 'sustained-1'],
    ]);
    click('sustained-1');
    expect(chosen).toEqual(['functional-sustained-1']);
  });
});
