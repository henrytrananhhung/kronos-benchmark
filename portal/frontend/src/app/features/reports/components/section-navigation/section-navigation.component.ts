import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

interface Link {
  /** The HTML ID that it leads to. */
  id: string;
  label: string;
}

/** The sections of each workload, in the order of the page. */
const FUNCTIONAL = [
  { id: 'correctness', label: 'Business correctness' },
  { id: 'evidence', label: 'Evidence' },
];
const NON_FUNCTIONAL = [
  { id: 'delivery', label: 'Workload delivery' },
  { id: 'performance', label: 'Performance' },
  { id: 'infrastructure', label: 'Infrastructure' },
  { id: 'generator', label: 'Load generator' },
];

/** The parts of a report and their sections, always in view. With several workloads, each part leads to them instead. */
@Component({
  selector: 'kronos-section-navigation',
  templateUrl: './section-navigation.component.html',
  styleUrl: './section-navigation.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'print:hidden' },
})
export class SectionNavigationComponent {
  readonly workloads = input.required<string[]>();
  /** The HTML ID of the section that somebody chose. */
  readonly jump = output<string>();

  protected readonly parts = computed<(Link & { links: Link[] })[]>(() => [
    { id: 'overview', label: 'Summary', links: [] },
    {
      id: 'functional',
      label: 'Functional Evaluation',
      links: [...this.links('functional', FUNCTIONAL), { id: 'unverified', label: 'Not verified' }],
    },
    {
      id: 'non-functional',
      label: 'Non-functional Evaluation',
      links: this.links('non-functional', NON_FUNCTIONAL),
    },
    { id: 'appendix', label: 'Appendix', links: this.links('details', []) },
  ]);

  private links(part: string, sections: Link[]): Link[] {
    const [first, ...others] = this.workloads();
    return others.length > 0
      ? this.workloads().map((id) => ({ id: `${part}-${id}`, label: id }))
      : first
        ? sections.map(({ id, label }) => ({ id: `${id}-${first}`, label }))
        : [];
  }
}
