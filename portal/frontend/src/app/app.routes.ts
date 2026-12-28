import { Routes } from '@angular/router';
import { guideTitle } from './shared/utils/guide-sections';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'my-app' },
  {
    path: 'my-app',
    title: 'My App · Kronos Benchmark',
    loadComponent: () =>
      import('./features/application/pages/start-page.component').then((m) => m.StartPageComponent),
  },
  {
    path: 'my-app/new',
    title: 'Before you begin · Kronos Benchmark',
    loadComponent: () =>
      import('./features/application/pages/new-page.component').then((m) => m.NewPageComponent),
  },
  {
    path: 'my-app/guide/:section',
    title: (route) => `${guideTitle(route.params['section'] as string)} · Integration Guide`,
    loadComponent: () =>
      import('./features/application/pages/guide-page.component').then((m) => m.GuidePageComponent),
  },
  { path: 'my-app/guide', pathMatch: 'full', redirectTo: 'my-app/guide/overview' },
  { path: 'my-app/setup', pathMatch: 'full', redirectTo: 'my-app/setup/connection' },
  {
    path: 'my-app/setup/:step',
    title: 'Setup · Kronos Benchmark',
    loadComponent: () =>
      import('./features/application/pages/setup-page.component').then((m) => m.SetupPageComponent),
  },
  {
    path: 'run',
    title: 'Run Benchmark · Kronos Benchmark',
    data: { preload: true },
    loadComponent: () =>
      import('./features/benchmark/pages/benchmark-page.component').then(
        (m) => m.BenchmarkPageComponent,
      ),
  },
  {
    path: 'reports',
    title: 'Reports · Kronos Benchmark',
    data: { preload: true },
    loadComponent: () =>
      import('./features/reports/pages/reports-page.component').then((m) => m.ReportsPageComponent),
  },
  {
    path: 'reports/:runId',
    title: 'Report · Kronos Benchmark',
    loadComponent: () =>
      import('./features/reports/pages/report-page.component').then((m) => m.ReportPageComponent),
  },
  {
    path: 'admin',
    title: 'Access · Kronos Benchmark',
    loadComponent: () =>
      import('./features/admin/pages/access-page.component').then((m) => m.AccessPageComponent),
  },
  {
    path: 'admin/audit',
    title: 'Audit · Kronos Benchmark',
    loadComponent: () =>
      import('./features/admin/pages/audit-page.component').then((m) => m.AuditPageComponent),
  },
  {
    path: 'admin/stop',
    title: 'Stop Kronos · Kronos Benchmark',
    loadComponent: () =>
      import('./features/admin/pages/stop-page.component').then((m) => m.StopPageComponent),
  },
  { path: '**', redirectTo: 'my-app' },
];
