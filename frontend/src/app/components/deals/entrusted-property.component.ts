import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { DsButtonComponent, DsCardComponent, DsToastService } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { Entrustment, EntrustOrigin, PeopleApiService, PropertyOwner } from '../../services/people-api.service';
import { serverMessage } from '../annonce-publication-panel.component';

/**
 * Bien confié à l'agence hors de la bourse : mandat papier ou accord verbal, et ses propriétaires. Le
 * nom est facultatif ; son absence n'est pas signalée comme un manque. Un mandat de la bourse a déjà sa
 * carte.
 */
@Component({
  selector: 'app-entrusted-property',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsCardComponent, WriteActionDirective],
  template: `
    @if (data(); as d) {
      @if (d.origin !== 'ATLAS') {
      <ds-card [pad]="true" elevation="xs">
        <section aria-labelledby="ep-title">
          <h2 class="ep-title" id="ep-title">Propriétaire</h2>
          @if (!d.entrusted) {
            <p class="ep-muted">Comment ce bien est-il confié à l’agence ?</p>
            <div class="ep-actions">
              <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="entrust('PAPER')">Mandat papier</ds-button>
              <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="entrust('VERBAL')">Accord verbal</ds-button>
            </div>
          } @else {
            <p class="ep-line">Confié à l’agence@if (d.agent) { · suivi par {{ d.agent }} }</p>
            @if (d.dossierId) {
              @if (!d.origin) {
                <div class="ep-actions" role="group" aria-label="Comment ce bien est-il confié ?">
                  <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="entrust('PAPER')">Mandat papier</ds-button>
                  <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" (dsClick)="entrust('VERBAL')">Accord verbal</ds-button>
                </div>
              }
              <p class="ep-muted">@if (d.origin) { {{ d.origin === 'PAPER' ? 'Mandat papier' : 'Accord verbal' }} · }<a [routerLink]="['/pro/dossiers', d.dossierId]">Ouvrir le dossier</a></p>
              @if (d.owners.length) {
                <ul class="ep-list" aria-label="Propriétaires du bien">
                  @for (o of d.owners; track o.id) {
                    <li>
                      <span class="ep-name">
                        @if (o.contactId) { <a [routerLink]="['/pro/contacts', o.contactId]">{{ o.name }}</a> } @else { {{ label(o) }} }
                        <span class="ep-muted">{{ details(o) }}</span>
                      </span>
                      <ds-button appWriteAction variant="ghost" size="sm" [disabled]="busy()" [ariaLabel]="'Retirer ' + label(o)" (dsClick)="remove(o)">Retirer</ds-button>
                    </li>
                  }
                </ul>
              }
              @if (adding()) {
                <form class="ep-form" (ngSubmit)="add()">
                  <label class="ds-field"><span class="ds-field__label">Nom (facultatif)</span><input class="ds-field__input" name="name" maxlength="255" [(ngModel)]="form.name" /></label>
                  <label class="ds-field"><span class="ds-field__label">Téléphone</span><input class="ds-field__input" name="phone" type="tel" maxlength="50" [(ngModel)]="form.phone" /></label>
                  <label class="ds-field"><span class="ds-field__label">E-mail</span><input class="ds-field__input" name="email" type="email" maxlength="255" [(ngModel)]="form.email" /></label>
                  <label class="ds-field"><span class="ds-field__label">Part du bien, en %</span><input class="ds-field__input" name="share" type="number" min="0.01" max="100" step="0.01" [(ngModel)]="form.share" /></label>
                  <label class="ep-check"><input type="checkbox" name="confidential" [(ngModel)]="form.confidential" /><span>Nom confidentiel : visible de vous, des managers et de l’administrateur</span></label>
                  <div class="ep-actions">
                    <ds-button variant="ghost" size="sm" (dsClick)="adding.set(false)">Annuler</ds-button>
                    <ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || (!form.name.trim() && !form.share)" (dsClick)="add()">Ajouter</ds-button>
                  </div>
                </form>
              } @else {
                <ds-button appWriteAction variant="ghost" size="sm" (dsClick)="adding.set(true)">Ajouter un propriétaire</ds-button>
              }
            }
          }
        </section>
      </ds-card>
      }
    }
  `,
  styles: [`
    .ep-title { margin: 0 0 8px; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .ep-line { margin: 0 0 4px; font-size: 14px; }
    .ep-muted { margin: 0 0 8px; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); }
    .ep-actions { display: flex; flex-wrap: wrap; gap: 8px; }
    .ep-list { list-style: none; margin: 0 0 8px; padding: 0; }
    .ep-list li { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 8px; padding: 8px 0; border-top: 1px solid var(--ds-divider); font-size: 14px; }
    .ep-name { display: flex; flex-direction: column; overflow-wrap: anywhere; }
    .ep-name .ep-muted { margin: 0; }
    .ep-form { display: grid; gap: 12px; }
    .ep-check { display: flex; align-items: flex-start; gap: 8px; min-height: 44px; font-size: 14px; line-height: 1.45; }
  `],
})
export class EntrustedPropertyComponent {
  readonly annonceId = input.required<number>();

  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly data = signal<Entrustment | null>(null);
  readonly busy = signal(false);
  readonly adding = signal(false);
  form = this.empty();

  constructor() {
    effect(() => {
      const id = this.annonceId();
      this.data.set(null);
      this.api.entrustment(id).subscribe({
        next: (d) => { if (id === this.annonceId()) this.data.set(d); },
        error: () => this.data.set(null),
      });
    });
  }

  label(o: PropertyOwner): string {
    return o.name ?? (o.confidential ? 'Propriétaire confidentiel' : 'Propriétaire anonyme');
  }

  details(o: PropertyOwner): string {
    const share = o.share == null ? '' : `${o.share.toLocaleString('fr-FR')} %`;
    return [share, o.confidential && o.name ? 'confidentiel' : ''].filter(Boolean).join(' · ');
  }

  entrust(origin: EntrustOrigin): void {
    const done = this.data()?.entrusted ? 'Enregistré' : 'Bien confié à l’agence : son dossier est ouvert';
    this.run(this.api.entrust(this.annonceId(), origin), done);
  }

  add(): void {
    const f = this.form;
    if (this.busy() || (!f.name.trim() && !f.share)) return;
    this.run(
      this.api.addOwner(this.annonceId(), {
        name: f.name.trim() || null, phone: f.phone.trim() || null, email: f.email.trim() || null,
        share: f.share, confidential: f.confidential,
      }),
      'Propriétaire ajouté',
      () => { this.form = this.empty(); this.adding.set(false); },
    );
  }

  remove(o: PropertyOwner): void {
    this.run(this.api.removeOwner(this.annonceId(), o.id), 'Propriétaire retiré');
  }

  private run(call: Observable<Entrustment>, done: string, after?: () => void): void {
    this.busy.set(true);
    call.subscribe({
      next: (d) => { this.busy.set(false); this.data.set(d); this.toasts.success(done); after?.(); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'L’enregistrement a échoué. Réessayez.')); },
    });
  }

  private empty(): { name: string; phone: string; email: string; share: number | null; confidential: boolean } {
    return { name: '', phone: '', email: '', share: null, confidential: false };
  }
}
