import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { RouterLink } from '@angular/router';
import { SetupFlow } from '../services/setup-flow.service';

/** What a team needs before it connects an application. */
@Component({
  selector: 'kronos-new-page',
  imports: [MatButtonModule, MatCardModule, RouterLink],
  templateUrl: './new-page.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NewPageComponent {
  protected readonly flow = inject(SetupFlow);
}
