import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsBadgeComponent, DsButtonComponent } from '../../../design-system';
import { PortailService, PortalAlert, describeAlert } from '../../../services/portail.service';
import { serverMessage } from '../../../components/annonce-publication-panel.component';

/** Lien de gestion reçu avec chaque alerte : voir la recherche suivie, l'arrêter. */
@Component({
  selector: 'app-portal-alert',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, DsBadgeComponent, DsButtonComponent],
  template: `
    <div class="al-page">
      <h1 class="al-title">Votre alerte WhatsApp</h1>
      @if (alert(); as a) {
        <div class="al-card">
          <div class="al-row">
            <span class="al-label">Recherche suivie</span>
            <ds-badge [status]="a.status === 'ACTIVE' ? 'success' : 'neutral'">{{ a.status === 'ACTIVE' ? 'Active' : 'Arrêtée' }}</ds-badge>
          </div>
          <p class="al-value">{{ describe(a) }}</p>
          <p class="al-muted">Numéro : {{ a.phone }} · créée le {{ a.createdAt | date: 'd MMMM y' }} · {{ a.sentCount }} envoi{{ a.sentCount > 1 ? 's' : '' }}@if (a.lastSentAt) {, dernier le {{ a.lastSentAt | date: 'd MMMM' }}}</p>
          @if (a.status === 'ACTIVE') {
            <div class="al-actions">
              <ds-button variant="ghost" size="md" [routerLink]="'/recherche'">Voir les annonces</ds-button>
              <ds-button variant="marine" size="md" [loading]="busy()" [disabled]="busy()" (dsClick)="stop(a)">Arrêter cette alerte</ds-button>
            </div>
          } @else {
            <p class="al-muted" role="status">Vous ne recevrez plus de message pour cette recherche. Vous pouvez en créer une autre depuis la recherche.</p>
          }
        </div>
      } @else if (error()) {
        <p class="al-muted" role="alert">{{ error() }}</p>
      }
      <p class="al-legal">Atlas Immobilier utilise votre numéro uniquement pour ces alertes ; il n'est pas transmis aux agences. Loi 09-08 : vous pouvez exercer vos droits d'accès, de rectification et d'opposition en écrivant à Atlas Immobilier (<a routerLink="/confidentialite">politique de confidentialité</a>).</p>
    </div>
  `,
  styles: [`
    .al-page { max-width: 720px; margin: 0 auto; padding: var(--ds-space-12) var(--ds-space-6); display: flex; flex-direction: column; gap: var(--ds-space-6); }
    .al-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); }
    .al-card { display: flex; flex-direction: column; gap: var(--ds-space-3); padding: var(--ds-space-6); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .al-row { display: flex; justify-content: space-between; align-items: center; gap: var(--ds-space-3); }
    .al-label { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .al-value { margin: 0; font-size: var(--ds-text-lg); font-weight: 600; color: var(--ds-text); }
    .al-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .al-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--ds-space-2); }
    .al-legal { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .al-legal a { display: inline; min-height: 0; min-width: 0; padding: 0; color: var(--ds-marine); }
  `],
})
export class PortalAlertComponent implements OnInit {
  private readonly portail = inject(PortailService);
  private readonly route = inject(ActivatedRoute);

  readonly alert = signal<PortalAlert | null>(null);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);

  ngOnInit(): void {
    const token = this.route.snapshot.paramMap.get('token') ?? '';
    this.portail.getAlert(token).subscribe({
      next: a => this.alert.set(a),
      error: () => this.error.set('Cette alerte est introuvable. Le lien a peut-être été mal copié.'),
    });
  }

  describe(a: PortalAlert): string {
    return describeAlert(a.criteria);
  }

  stop(a: PortalAlert): void {
    this.busy.set(true);
    this.portail.stopAlert(a.token).subscribe({
      next: x => { this.busy.set(false); this.alert.set(x); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'L’alerte n’a pas pu être arrêtée. Réessayez.')); },
    });
  }
}
