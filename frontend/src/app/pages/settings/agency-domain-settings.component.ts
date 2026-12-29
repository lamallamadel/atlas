import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent, DsToastService } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { CustomDomain, CustomDomainApiService, CustomDomainAvailability, domainStatusLabel } from '../../services/custom-domain-api.service';

/** Nom de domaine plausible : étiquettes de lettres, chiffres et tirets, au moins un point. */
export function domainError(value: string): string | null {
  const d = value.trim().toLowerCase().replace(/\.$/, '');
  if (!d) return null;
  return /^(?=.{4,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/.test(d)
    ? null
    : 'Nom de domaine non valide, par exemple immo.mon-agence.ma.';
}

/**
 * Paramètres → Informations : domaine propre de l'agence (SF-13, EX-MB-005). L'administrateur
 * ajoute son domaine, crée chez son hébergeur DNS les deux enregistrements affichés, puis vérifie.
 * Une fois vérifié, la plateforme fait émettre le certificat ; le domaine passe « Actif en https »
 * quand Atlas l'a vu s'ouvrir en https. Tant que la cible du CNAME n'est pas réglée sur le serveur,
 * la carte dit que le domaine propre n'est pas encore ouvert et ne propose pas l'ajout. Réservé à
 * l'administrateur : un manager ne voit pas la carte.
 */
@Component({
  selector: 'app-agency-domain-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsInputComponent],
  template: `
    @if (allowed()) {
      <ds-card [pad]="true" elevation="xs">
        <div class="ad-card">
          <div>
            <h3 class="ad-title">Domaine propre</h3>
            <p class="ad-muted">Vos clients ouvrent la page de l'agence à votre adresse, par exemple immo.mon-agence.ma, avec vos couleurs et votre logo.</p>
          </div>
          @for (d of domains(); track d.domain) {
            <div class="ad-domain" data-testid="custom-domain">
              <div class="ad-row">
                <span class="ad-name">{{ d.domain }}</span>
                <ds-badge [status]="status(d).tone" size="sm">{{ status(d).label }}</ds-badge>
              </div>
              @if (!d.dnsConfigured) {
                <p class="ad-muted">Créez ces deux enregistrements chez votre hébergeur de domaine, puis vérifiez. La prise en compte peut prendre quelques heures.</p>
                <dl class="ad-dns">
                  <div><dt>CNAME</dt><dd><code>{{ d.domain }}</code> → <code>{{ d.cnameTarget }}</code></dd></div>
                  <div><dt>TXT</dt><dd><code>{{ d.domain }}</code> → <code>{{ d.txtVerificationCode }}</code></dd></div>
                </dl>
              } @else if (d.status === 'active') {
                <p class="ad-muted">Votre domaine est ouvert en https : <a [href]="'https://' + d.domain" target="_blank" rel="noopener">https://{{ d.domain }}</a> affiche la page de l'agence.</p>
              } @else {
                <p class="ad-muted">Domaine vérifié. Le certificat https est en cours d'émission : la page de l'agence s'ouvrira à cette adresse dès qu'il sera prêt, en général sous quelques heures.</p>
              }
              <div class="ad-actions">
                @if (!d.dnsConfigured) {
                  <ds-button variant="marine" size="sm" [loading]="busy() === d.domain" [disabled]="!!busy()" (dsClick)="verify(d)">Vérifier</ds-button>
                }
                <ds-button variant="ghost" size="sm" [disabled]="!!busy()" (dsClick)="remove(d)">Retirer</ds-button>
              </div>
            </div>
          } @empty {
            @if (availability()?.available === false) {
              <p class="ad-muted" data-testid="custom-domain-closed">Le domaine propre n'est pas encore ouvert sur Atlas. Vous pourrez ajouter le vôtre ici dès son ouverture.</p>
            } @else {
              <form class="ad-form" (ngSubmit)="add()" novalidate>
                <ds-input label="Votre domaine" name="domain" placeholder="immo.mon-agence.ma" [(ngModel)]="draft"
                  [error]="draftError()" (ngModelChange)="edited.set(edited() + 1)"></ds-input>
                <ds-button variant="marine" size="md" nativeType="submit" [loading]="busy() === 'add'"
                  [disabled]="!!busy() || !draft.trim() || !!draftError()">Ajouter</ds-button>
              </form>
            }
          }
        </div>
      </ds-card>
    }
  `,
  styles: [`
    .ad-card { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .ad-title { margin: 0; font-size: var(--ds-text-base); font-weight: 700; color: var(--ds-marine); }
    .ad-muted { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); max-width: 72ch; }
    .ad-domain { display: flex; flex-direction: column; gap: var(--ds-space-2); padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-divider); }
    .ad-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); }
    .ad-name { font-weight: 700; color: var(--ds-text); overflow-wrap: anywhere; }
    .ad-dns { display: flex; flex-direction: column; gap: var(--ds-space-2); margin: 0; }
    .ad-dns div { display: flex; gap: var(--ds-space-3); align-items: baseline; }
    .ad-dns dt { min-width: 56px; font-size: var(--ds-text-xs); font-weight: 700; color: var(--ds-text-muted); }
    .ad-dns dd { margin: 0; overflow-wrap: anywhere; }
    .ad-dns code { font-size: var(--ds-text-sm); }
    .ad-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .ad-form { display: flex; flex-wrap: wrap; align-items: flex-end; gap: var(--ds-space-3); }
    :host-context([data-theme='dark']) .ad-title, :host-context(.dark-theme) .ad-title { color: var(--ds-marine-light); }
  `],
})
export class AgencyDomainSettingsComponent {
  private readonly api = inject(CustomDomainApiService);
  private readonly toast = inject(DsToastService);

  /** Faux pour un manager (403) : la carte n'apparaît pas. */
  readonly allowed = signal(false);
  readonly domains = signal<CustomDomain[]>([]);
  readonly availability = signal<CustomDomainAvailability | null>(null);
  readonly busy = signal<string | null>(null);
  readonly edited = signal(0);
  draft = '';

  constructor() {
    this.load();
  }

  status(d: CustomDomain) {
    return domainStatusLabel(d);
  }

  draftError(): string | null {
    this.edited();
    return domainError(this.draft);
  }

  add(): void {
    if (!this.draft.trim() || this.draftError()) return;
    this.busy.set('add');
    this.api.add(this.draft.trim()).subscribe({
      next: (d) => {
        this.busy.set(null);
        this.draft = '';
        this.domains.set([d]);
        this.toast.success('Domaine ajouté. Créez maintenant les deux enregistrements indiqués.');
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'Le domaine n’a pas pu être ajouté.'));
      },
    });
  }

  verify(d: CustomDomain): void {
    this.busy.set(d.domain);
    this.api.verify(d.domain).subscribe({
      next: (r) => {
        this.busy.set(null);
        if (r.verified) this.toast.success('Domaine vérifié.');
        else this.toast.error('L’enregistrement TXT n’est pas encore visible. Réessayez dans quelques heures.');
        this.load();
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'La vérification n’a pas pu être faite.'));
      },
    });
  }

  remove(d: CustomDomain): void {
    this.busy.set(d.domain);
    this.api.remove(d.domain).subscribe({
      next: () => {
        this.busy.set(null);
        this.domains.update((list) => list.filter((x) => x.domain !== d.domain));
        this.toast.success('Domaine retiré.');
      },
      error: (err) => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, 'Le domaine n’a pas pu être retiré.'));
      },
    });
  }

  private load(): void {
    this.api.list().subscribe({
      next: (list) => {
        this.allowed.set(true);
        this.domains.set(list);
        if (!this.availability()) {
          this.api.availability().subscribe({ next: (a) => this.availability.set(a), error: () => undefined });
        }
      },
      error: (err: HttpErrorResponse) => this.allowed.set(err.status !== 403 && err.status !== 401),
    });
  }
}
