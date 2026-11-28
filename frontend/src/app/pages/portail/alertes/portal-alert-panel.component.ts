import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnInit, Output, inject, signal } from '@angular/core';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DsButtonComponent, DsCheckboxComponent, DsIconComponent, DsInputComponent } from '../../../design-system';
import { AlertCriteria, PortailService, PortalAlert, describeAlert } from '../../../services/portail.service';
import { serverMessage } from '../../../components/annonce-publication-panel.component';

/**
 * Alerte WhatsApp sans compte depuis la recherche : numéro, rappel des critères, consentement
 * explicite (texte fourni par le serveur et conservé avec l'alerte).
 */
@Component({
  selector: 'app-portal-alert-panel',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe, FormsModule, RouterLink, DsButtonComponent, DsCheckboxComponent, DsIconComponent, DsInputComponent],
  template: `
    <section class="pa" aria-labelledby="pa-title">
      @if (created(); as a) {
        <div class="pa-done" role="status">
          <ds-icon name="check" [size]="20"></ds-icon>
          <div>
            <h2 id="pa-title" class="pa-title">{{ 'Alerte active' | t }}</h2>
            <p class="pa-text">{{ 'Vous recevrez sur WhatsApp ({phone}) les nouvelles annonces « {summary} », au plus une fois par jour. Un message de confirmation vient de partir ; répondez STOP pour arrêter.' | t: { phone: a.phone, summary: summary } }}</p>
            <a class="pa-link" [routerLink]="['/alertes', a.token]">{{ 'Gérer cette alerte' | t }}</a>
          </div>
        </div>
      } @else {
        <h2 id="pa-title" class="pa-title">{{ 'Recevoir les nouvelles annonces sur WhatsApp' | t }}</h2>
        @if (criteria) {
          <p class="pa-text">{{ 'Recherche suivie : ' | t }}<strong>{{ summary }}</strong>. {{ 'Sans compte, sans mot de passe.' | t }}</p>
          <form class="pa-form" (ngSubmit)="submit()" novalidate>
            <ds-input [label]="'Numéro WhatsApp' | t" name="phone" type="tel" placeholder="06 12 34 56 78" autocomplete="tel"
              [(ngModel)]="phone" [error]="phoneError()"></ds-input>
            <ds-checkbox name="consent" [(ngModel)]="consent" [label]="consentText() | t"></ds-checkbox>
            <div class="pa-actions">
              <ds-button variant="ghost" size="md" (dsClick)="closed.emit()">{{ 'Annuler' | t }}</ds-button>
              <ds-button variant="copper" size="md" nativeType="submit" prefixIcon="bell" [loading]="busy()" [disabled]="busy() || !consent || !phone.trim()">{{ "Créer l'alerte" | t }}</ds-button>
            </div>
          </form>
        } @else {
          <p class="pa-text">{{ "Choisissez d'abord une ville dans les filtres : l'alerte suit la recherche affichée." | t }}</p>
          <div class="pa-actions"><ds-button variant="ghost" size="md" (dsClick)="closed.emit()">{{ 'Fermer' | t }}</ds-button></div>
        }
      }
    </section>
  `,
  styles: [`
    .pa { display: flex; flex-direction: column; gap: var(--ds-space-3); padding: var(--ds-space-5); margin-bottom: var(--ds-space-6); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .pa-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-lg); color: var(--ds-marine); }
    .pa-text { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .pa-text strong { color: var(--ds-text); }
    .pa-form { display: flex; flex-direction: column; gap: var(--ds-space-4); max-width: 640px; }
    .pa-actions { display: flex; justify-content: flex-end; gap: var(--ds-space-2); }
    .pa-done { display: flex; gap: var(--ds-space-3); align-items: flex-start; }
    .pa-done > ds-icon { color: var(--ds-success); flex: none; margin-top: 4px; }
    .pa-done .pa-title { margin-bottom: var(--ds-space-1); }
    .pa-link { display: inline-block; min-height: 0; padding: 0; margin-top: var(--ds-space-2); font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-marine); }
  `],
})
export class PortalAlertPanelComponent implements OnInit {
  private readonly portail = inject(PortailService);

  @Input() criteria: AlertCriteria | null = null;
  @Output() readonly closed = new EventEmitter<void>();

  readonly consentText = signal('J’accepte de recevoir ces alertes sur WhatsApp. Je peux arrêter à tout moment en répondant STOP.');
  readonly busy = signal(false);
  readonly phoneError = signal<string | null>(null);
  readonly created = signal<PortalAlert | null>(null);
  phone = '';
  consent = false;

  private readonly i18n = inject(PortalI18nService);

  get summary(): string {
    return this.criteria ? describeAlert(this.criteria, (x, p) => this.i18n.t(x, p), n => this.i18n.num(n)) : '';
  }

  ngOnInit(): void {
    this.portail.alertConsent().subscribe({ next: c => this.consentText.set(c.text), error: () => undefined });
  }

  submit(): void {
    if (!this.criteria || !this.consent) return;
    this.phoneError.set(null);
    this.busy.set(true);
    this.portail.createAlert({ phone: this.phone, criteria: this.criteria, consent: true, locale: this.i18n.isArabic() ? 'ar' : 'fr' }).subscribe({
      next: a => { this.busy.set(false); this.created.set(a); },
      error: err => {
        this.busy.set(false);
        this.phoneError.set(this.i18n.isArabic() ? this.i18n.t("L'alerte n'a pas été créée. Vérifiez le numéro.") : serverMessage(err, 'L’alerte n’a pas été créée. Vérifiez le numéro.'));
      },
    });
  }
}
