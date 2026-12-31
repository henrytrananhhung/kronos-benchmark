import { NgComponentOutlet } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  Type,
  untracked,
  viewChild,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MessageComponent } from '~/shared/components/message/message.component';
import { GUIDE_SECTIONS, GuideSectionId } from '~/shared/utils/guide-sections';
import { GuideAuditComponent } from '../components/guide-audit/guide-audit.component';
import { GuideAuthenticationComponent } from '../components/guide-authentication/guide-authentication.component';
import { GuideBenchmarksComponent } from '../components/guide-benchmarks/guide-benchmarks.component';
import { GuideBusinessApisComponent } from '../components/guide-business-apis/guide-business-apis.component';
import { GuideCleanupComponent } from '../components/guide-cleanup/guide-cleanup.component';
import { GuideFormatsComponent } from '../components/guide-formats/guide-formats.component';
import { GuideImplementationComponent } from '../components/guide-implementation/guide-implementation.component';
import { GuideManagementComponent } from '../components/guide-management/guide-management.component';
import { GuideMonitoringComponent } from '../components/guide-monitoring/guide-monitoring.component';
import { GuideOverviewComponent } from '../components/guide-overview/guide-overview.component';
import { GuidePreparationComponent } from '../components/guide-preparation/guide-preparation.component';
import { GuideReferencesComponent } from '../components/guide-references/guide-references.component';
import { GuideReportsComponent } from '../components/guide-reports/guide-reports.component';
import { GuideSeedComponent } from '../components/guide-seed/guide-seed.component';
import { GuideToolsComponent } from '../components/guide-tools/guide-tools.component';
import { GuideTrialComponent } from '../components/guide-trial/guide-trial.component';
import { GuideTroubleshootingComponent } from '../components/guide-troubleshooting/guide-troubleshooting.component';
import { GuideWalkthroughComponent } from '../components/guide-walkthrough/guide-walkthrough.component';
import { ConfigurationStore } from '../services/configuration.store';

const CONTENT: Record<GuideSectionId, Type<unknown>> = {
  overview: GuideOverviewComponent,
  'before-you-begin': GuidePreparationComponent,
  'what-to-implement': GuideImplementationComponent,
  'management-api': GuideManagementComponent,
  seed: GuideSeedComponent,
  audit: GuideAuditComponent,
  cleanup: GuideCleanupComponent,
  authentication: GuideAuthenticationComponent,
  formats: GuideFormatsComponent,
  'business-apis': GuideBusinessApisComponent,
  walkthrough: GuideWalkthroughComponent,
  tools: GuideToolsComponent,
  trial: GuideTrialComponent,
  benchmarks: GuideBenchmarksComponent,
  reports: GuideReportsComponent,
  monitoring: GuideMonitoringComponent,
  troubleshooting: GuideTroubleshootingComponent,
  references: GuideReferencesComponent,
};

/** Where the reader came from, by the beginning of the address. */
const ORIGINS: [string, string][] = [
  ['/my-app/setup', 'the setup'],
  ['/my-app/new', 'Before you begin'],
  ['/run', 'Run Benchmark'],
  ['/reports', 'Reports'],
];

/**
 * The Integration Guide, one section at a time. The open configuration stays in its store, with changes that are not
 * saved, so people can read here and go back to the same place.
 */
@Component({
  selector: 'kronos-guide-page',
  imports: [MatButtonModule, MessageComponent, NgComponentOutlet, RouterLink],
  templateUrl: './guide-page.component.html',
  styleUrl: './guide-page.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'warnBeforeLeaving($event)' },
})
export class GuidePageComponent {
  private readonly store = inject(ConfigurationStore);
  private readonly content = viewChild<ElementRef<HTMLElement>>('content');

  /** From the address. */
  readonly section = input<string>();

  protected readonly groups = [...new Set(GUIDE_SECTIONS.map(({ group }) => group))].map(
    (title) => ({ title, sections: GUIDE_SECTIONS.filter(({ group }) => group === title) }),
  );
  private readonly position = computed(() =>
    Math.max(
      0,
      GUIDE_SECTIONS.findIndex(({ id }) => id === this.section()),
    ),
  );
  protected readonly current = computed(() => GUIDE_SECTIONS[this.position()]);
  protected readonly previous = computed(() => GUIDE_SECTIONS.at(this.position() - 1));
  protected readonly isFirst = computed(() => this.position() === 0);
  protected readonly next = computed(() => GUIDE_SECTIONS.at(this.position() + 1));
  protected readonly component = computed(() => CONTENT[this.current().id]);

  protected readonly unsaved = computed(() => this.store.opened() && this.store.dirty());
  private readonly router = inject(Router);
  protected readonly back = origin(this.router);
  /** With the query of the address, which names the application. */
  protected readonly backLink = this.router.parseUrl(this.back.url);

  constructor() {
    // The link that was pressed is above the new text, so the focus goes to the text.
    let shown: string | null = null;
    effect(() => {
      const section = this.current().id;
      if (shown !== null && shown !== section) {
        untracked(this.content)?.nativeElement.focus({ preventScroll: true });
      }
      shown = section;
    });
  }

  protected warnBeforeLeaving(event: BeforeUnloadEvent): void {
    if (this.unsaved()) {
      event.preventDefault();
    }
  }
}

/** The page before the guide, with its step and application, or My App. */
function origin(router: Router): { label: string; url: string } {
  const url = router.currentNavigation()?.previousNavigation?.finalUrl?.toString() ?? '';
  const known = ORIGINS.find(([start]) => url.startsWith(start));
  return known ? { label: known[1], url } : { label: 'My App', url: '/my-app' };
}
