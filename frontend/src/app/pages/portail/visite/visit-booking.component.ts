import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { DsBadgeComponent, DsButtonComponent } from '../../../design-system';
import { PortailService, VisitBooking } from '../../../services/portail.service';
import { serverMessage } from '../../../components/annonce-publication-panel.component';
import { visitDateLabel } from '../annonce-detail/visit-booking-panel.component';

/** Lien personnel reçu avec la confirmation : voir sa visite, l'annuler. */
@Component({
  selector: 'app-visit-booking',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe, RouterLink, DsBadgeComponent, DsButtonComponent],
  template: `
    <div class="vv-page">
      <h1 class="vv-title">{{ 'Votre visite' | t }}</h1>
      @if (visit(); as v) {
        <div class="vv-card">
          <div class="vv-row">
            <span class="vv-label">{{ v.annonceTitle || ('Bien immobilier' | t) }}</span>
            <ds-badge [status]="badge(v)">{{ statusLabel(v) | t }}</ds-badge>
          </div>
          <p class="vv-when"><bdi>{{ when(v) }}</bdi></p>
          @if (v.address || v.city) {
            <p class="vv-muted">{{ place(v) }}</p>
          }
          <p class="vv-muted">{{ 'Avec {agency}' | t: { agency: v.agency || '' } }} · {{ 'Numéro' | t }} <bdi dir="ltr">{{ v.phone }}</bdi></p>
          @if (v.cancellable) {
            @if (confirming()) {
              <div class="vv-confirm" role="group" [attr.aria-label]="confirmLabel | t">
                <p class="vv-muted">{{ "Annuler cette visite ? Le créneau sera proposé à d'autres visiteurs." | t }}</p>
                <div class="vv-actions">
                  <ds-button variant="ghost" size="md" (dsClick)="confirming.set(false)">{{ 'Garder ma visite' | t }}</ds-button>
                  <ds-button variant="marine" size="md" [loading]="busy()" [disabled]="busy()" (dsClick)="cancel(v)">{{ 'Oui, annuler' | t }}</ds-button>
                </div>
              </div>
            } @else {
              <div class="vv-actions">
                <ds-button variant="ghost" size="md" [routerLink]="['/annonces', v.annonceId]">{{ "Revoir l'annonce" | t }}</ds-button>
                <ds-button variant="marine" size="md" (dsClick)="confirming.set(true)">{{ 'Annuler la visite' | t }}</ds-button>
              </div>
            }
          } @else if (v.status === 'CANCELLED') {
            <p class="vv-muted" role="status">{{ "Cette visite est annulée. Vous pouvez en réserver une autre depuis l'annonce." | t }}</p>
            <div class="vv-actions">
              <ds-button variant="ghost" size="md" [routerLink]="['/annonces', v.annonceId]">{{ "Revoir l'annonce" | t }}</ds-button>
            </div>
          }
        </div>
      } @else if (error()) {
        <p class="vv-muted" role="alert">{{ error() }}</p>
      }
      <p class="vv-legal">{{ "Vos coordonnées sont transmises à l'agence qui publie l'annonce, uniquement pour cette visite. Loi 09-08 : vous pouvez exercer vos droits d'accès, de rectification et d'opposition auprès de l'agence." | t }} (<a routerLink="/confidentialite">{{ 'politique de confidentialité' | t }}</a>).</p>
    </div>
  `,
  styles: [`
    .vv-page { max-width: 720px; margin: 0 auto; padding: var(--ds-space-12) var(--ds-space-6); display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .vv-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); }
    .vv-card { display: flex; flex-direction: column; gap: var(--ds-space-3); padding: var(--ds-space-6); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .vv-row { display: flex; justify-content: space-between; align-items: center; gap: var(--ds-space-3); }
    .vv-label { font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text-muted); }
    .vv-when { margin: 0; font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .vv-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .vv-confirm { display: flex; flex-direction: column; gap: var(--ds-space-3); padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-border); }
    .vv-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--ds-space-2); }
    .vv-legal { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .vv-legal a { display: inline; min-height: 0; min-width: 0; padding: 0; color: var(--ds-marine); text-decoration: underline; }
  `],
})
export class VisitBookingComponent implements OnInit {
  private readonly portail = inject(PortailService);
  private readonly route = inject(ActivatedRoute);
  private readonly i18n = inject(PortalI18nService);

  readonly visit = signal<VisitBooking | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  readonly confirming = signal(false);
  readonly confirmLabel = "Confirmer l'annulation";

  ngOnInit(): void {
    const token = this.route.snapshot.paramMap.get('token') ?? '';
    this.portail.getVisit(token).subscribe({
      next: v => this.visit.set(v),
      error: () => this.error.set(this.i18n.t('Cette visite est introuvable. Le lien a peut-être été mal copié.')),
    });
  }

  when(v: VisitBooking): string {
    const opts: Intl.DateTimeFormatOptions = { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', hour: '2-digit', minute: '2-digit' };
    return visitDateLabel(v.start, this.i18n.lang(), opts);
  }

  place(v: VisitBooking): string {
    return [v.address, v.city].filter(Boolean).join(', ');
  }

  badge(v: VisitBooking): 'success' | 'neutral' | 'error' {
    return v.status === 'BOOKED' ? 'success' : v.status === 'CANCELLED' ? 'error' : 'neutral';
  }

  statusLabel(v: VisitBooking): string {
    return v.status === 'BOOKED' ? 'Confirmée' : v.status === 'CANCELLED' ? 'Annulée' : 'Passée';
  }

  cancel(v: VisitBooking): void {
    this.busy.set(true);
    this.portail.cancelVisit(v.token).subscribe({
      next: x => { this.busy.set(false); this.confirming.set(false); this.visit.set(x); },
      error: err => { this.busy.set(false); this.error.set(this.i18n.t(serverMessage(err, 'La visite n’a pas pu être annulée. Réessayez.'))); },
    });
  }
}
