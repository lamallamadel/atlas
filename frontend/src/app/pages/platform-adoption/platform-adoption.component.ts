import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { forkJoin } from 'rxjs';
import { PageHeaderComponent } from '../../design-system/patterns/page-header/page-header.component';
import { AgencyFeedbackApiService, AgencyUsageRow, PlatformFeedback } from '../../services/agency-feedback-api.service';

/**
 * Usage des agences et avis reçus, pour l'équipe de la plateforme (vague 3 du plan « 5 CRM »,
 * action 15). Comptes bruts sur 30 jours ; un avis n'est publiable que si l'agence a coché l'accord.
 */
@Component({
  selector: 'app-platform-adoption',
  standalone: true,
  imports: [DatePipe, PageHeaderComponent],
  templateUrl: './platform-adoption.component.html',
  styleUrls: ['./platform-adoption.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PlatformAdoptionComponent implements OnInit {
  private readonly api = inject(AgencyFeedbackApiService);

  readonly usage = signal<AgencyUsageRow[]>([]);
  readonly reviews = signal<PlatformFeedback[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);

  ngOnInit(): void {
    forkJoin({ usage: this.api.usage(), reviews: this.api.reviews() }).subscribe({
      next: ({ usage, reviews }) => {
        this.usage.set(usage);
        this.reviews.set(reviews);
        this.loading.set(false);
      },
      error: () => {
        this.failed.set(true);
        this.loading.set(false);
      },
    });
  }

  stars(n: number): string {
    return '★'.repeat(n) + '☆'.repeat(Math.max(0, 5 - n));
  }
}
