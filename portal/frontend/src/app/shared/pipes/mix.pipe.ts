import { Pipe, PipeTransform } from '@angular/core';
import { operationsIn } from '../models/operations';

/** Shares of a mix in short, for example "70/20/10", in the order of the operations. */
@Pipe({ name: 'mix' })
export class MixPipe implements PipeTransform {
  transform(mix: Readonly<Record<string, number>>): string {
    return operationsIn(mix)
      .map(({ value }) => value)
      .join('/');
  }
}
