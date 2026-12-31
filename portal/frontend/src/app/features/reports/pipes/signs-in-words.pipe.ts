import { Pipe, PipeTransform } from '@angular/core';
import { signsInWords } from '~/shared/utils/signed';

/** A stored text of the worker or of the application, without a number that has a minus in front of it. */
@Pipe({ name: 'signsInWords' })
export class SignsInWordsPipe implements PipeTransform {
  transform(text: string): string {
    return signsInWords(text);
  }
}
