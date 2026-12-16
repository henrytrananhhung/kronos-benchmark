import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatTabsModule } from '@angular/material/tabs';
import { RouterLink, RouterLinkActive } from '@angular/router';

@Component({
  selector: 'kronos-navigation',
  imports: [MatTabsModule, RouterLink, RouterLinkActive],
  templateUrl: './navigation.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NavigationComponent {
  protected readonly pages = [
    { path: '/my-app', label: 'My App' },
    { path: '/run', label: 'Run Benchmark' },
    { path: '/reports', label: 'Reports' },
  ];
}
