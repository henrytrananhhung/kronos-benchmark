import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'my-app' },
  {
    path: 'my-app',
    title: 'My App · Kronos Benchmark',
    loadComponent: () =>
      import('./features/application/pages/application-page.component').then(
        (m) => m.ApplicationPageComponent,
      ),
  },
  {
    path: 'run',
    title: 'Run Benchmark · Kronos Benchmark',
    loadComponent: () =>
      import('./features/benchmark/pages/benchmark-page.component').then(
        (m) => m.BenchmarkPageComponent,
      ),
  },
  {
    path: 'reports',
    title: 'Reports · Kronos Benchmark',
    loadComponent: () =>
      import('./features/reports/pages/reports-page.component').then((m) => m.ReportsPageComponent),
  },
  {
    path: 'reports/:runId',
    title: 'Report · Kronos Benchmark',
    loadComponent: () =>
      import('./features/reports/pages/report-page.component').then((m) => m.ReportPageComponent),
  },
  { path: '**', redirectTo: 'my-app' },
];
