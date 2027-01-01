import { Component, input, Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { ChartLine, TimeChartComponent } from './time-chart.component';

/** Stands in for a chart, which needs a canvas that the test browser does not have. For tests. */
@Component({ selector: 'kronos-time-chart', template: '' })
export class TimeChartStubComponent {
  readonly title = input.required<string>();
  readonly unit = input.required<string>();
  readonly lines = input.required<ChartLine[]>();
  readonly load = input<number>();
  readonly range = input<{ from: number; to: number }>();
  readonly start = input<string | null>();
  readonly sampleSeconds = input<number>();
  readonly logarithmic = input(false);
  readonly alone = input(false);
}

/** Replaces the charts in the components that draw them. For tests. */
export function stubCharts(...components: Type<unknown>[]): void {
  for (const component of components) {
    TestBed.overrideComponent(component, {
      remove: { imports: [TimeChartComponent] },
      add: { imports: [TimeChartStubComponent] },
    });
  }
}

/** What each chart was told to draw, in the order of the page. For tests. */
export function chartsOf(fixture: ComponentFixture<unknown>): TimeChartStubComponent[] {
  return fixture.debugElement
    .queryAll(By.directive(TimeChartStubComponent))
    .map(({ componentInstance }) => componentInstance as TimeChartStubComponent);
}
