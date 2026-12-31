import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AnnonceBuyerMatchesComponent } from '../annonce-buyer-matches.component';
import { DsBadgeComponent, DsCardComponent, DsSkeletonComponent } from '../../design-system';
import type { DossierMandateListing, DossierMandateSheet } from '../../services/dossier-api.service';
import { MANDATE_STATUS, MANDATE_TYPE_LABELS, commissionLabel } from '../../services/mandate-api.service';
import { annonceStatusLabel, formatAnnoncePrice } from '../../utils/annonce-format';
import { categoryLabel } from '../../utils/annonce-referentials';
import type { DossierType } from '../../utils/dossier-types';

interface Fact { label: string; value: string; }

const ORIGIN: Record<string, string> = { PAPER: 'Mandat papier', VERBAL: 'Accord verbal' };

/** « 12 janvier 2027 ». */
function day(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
}

/** Qui l'agence cherche pour ce bien : des acquéreurs pour une vente, des locataires pour une location. */
export function mandateSeeker(type: DossierType): { one: string; many: string } {
  return type.code === 'CRM_MANDATE_RENT' ? { one: 'locataire', many: 'locataires' } : { one: 'acquéreur', many: 'acquéreurs' };
}

/**
 * Fiche d'un dossier de mandat (SF-03 EX-CRM-055) : le bien confié, le mandat, sa diffusion. Lus sur
 * le mandat lié et les annonces du bien ; rien n'est saisi ici.
 */
@Component({
  selector: 'app-dossier-mandate',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsBadgeComponent, DsCardComponent, DsSkeletonComponent],
  template: `
    @if (failed()) {
      <ds-card [pad]="true" elevation="xs">
        <section aria-labelledby="dm-failed">
          <h2 class="dm-title" id="dm-failed">Bien confié</h2>
          <p class="dm-muted" role="alert">Le bien et le mandat n’ont pas pu être chargés.</p>
        </section>
      </ds-card>
    } @else if (!sheet()) {
      <ds-skeleton variant="rect" width="100%" height="220px" [animate]="true"></ds-skeleton>
    } @else {
      <ds-card [pad]="true" elevation="xs">
        <section class="dm" aria-labelledby="dm-good">
          <h2 class="dm-title" id="dm-good">Bien confié</h2>
          @if (sheet()!.property; as p) {
            <p class="dm-strong">{{ p.title || 'Bien sans titre' }}</p>
            @if (goodLine()) { <p class="dm-muted">{{ goodLine() }}</p> }
            <dl class="dm-facts">
              @for (f of goodFacts(); track f.label) { <div><dt>{{ f.label }}</dt><dd>{{ f.value }}</dd></div> }
            </dl>
          } @else {
            <p class="dm-muted">Bien à préciser : aucun bien n’est encore rattaché à ce dossier.</p>
          }
        </section>
      </ds-card>

      <ds-card [pad]="true" elevation="xs">
        <section class="dm" aria-labelledby="dm-mandate">
          <div class="dm-head">
            <h2 class="dm-title" id="dm-mandate">Mandat</h2>
            @if (status(); as s) { <ds-badge [status]="s.status" size="sm" [showDot]="false">{{ s.label }}</ds-badge> }
          </div>
          @if (sheet()!.mandate; as m) {
            <dl class="dm-facts">
              @for (f of mandateFacts(); track f.label) { <div><dt>{{ f.label }}</dt><dd>{{ f.value }}</dd></div> }
            </dl>
            @if (m.origin !== 'ATLAS') {
              <p class="dm-muted">Conclu hors d’Atlas : sa durée et ses honoraires ne sont pas enregistrés ici.</p>
            }
          } @else {
            <p class="dm-muted">Aucun mandat enregistré pour ce dossier.</p>
          }
        </section>
      </ds-card>

      <ds-card [pad]="true" elevation="xs">
        <section class="dm" aria-labelledby="dm-listings">
          <h2 class="dm-title" id="dm-listings">Diffusion</h2>
          @if (sheet()!.listings.length) {
            <ul class="dm-list" aria-label="Annonces du bien">
              @for (l of sheet()!.listings; track l.id) {
                <li class="dm-item">
                  <a class="dm-link" [routerLink]="['/pro/annonces', l.id]">{{ l.title || 'Annonce n° ' + l.id }}</a>
                  <span class="dm-muted">{{ listingLine(l) }}</span>
                </li>
              }
            </ul>
          } @else {
            <p class="dm-muted">Aucune annonce pour ce bien : il n’est pas encore diffusé.</p>
          }
          <dl class="dm-counts">
            <div><dt>Visites planifiées</dt><dd>{{ sheet()!.visits }}</dd></div>
            <div><dt>Offres reçues</dt><dd>{{ sheet()!.offers }}</dd></div>
          </dl>
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
    .dm { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .dm-head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .dm-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .dm-strong { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.5; color: var(--ds-text); overflow-wrap: anywhere; }
    .dm-muted { margin: 0; font-size: 13px; line-height: 1.5; color: var(--ds-text-muted); overflow-wrap: anywhere; }
    .dm-facts { display: flex; flex-direction: column; gap: 10px; margin: 0; }
    .dm-facts:empty { display: none; }
    dt { font-size: 12px; color: var(--ds-text-muted); }
    dd { margin: 0; font-size: 14px; font-weight: 600; line-height: 1.4; color: var(--ds-text); overflow-wrap: anywhere; }
    .dm-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .dm-item { display: flex; flex-direction: column; min-width: 0; }
    .dm-link { align-self: flex-start; justify-content: flex-start; text-align: start; font-size: 14px; font-weight: 600; color: var(--ds-marine); overflow-wrap: anywhere; }
    .dm-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .dm-counts { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--ds-space-3); margin: 0; padding-top: var(--ds-space-3); border-top: 1px solid var(--ds-divider); }
    .dm-counts dd { font-size: 18px; }
  `],
})
export class DossierMandateComponent {
  /** Absente pendant la lecture. */
  readonly sheet = input<DossierMandateSheet | null>(null);
  readonly failed = input(false);
  readonly type = input.required<DossierType>();

  readonly status = computed(() => {
    const m = this.sheet()?.mandate;
    return m?.origin === 'ATLAS' && m.status ? MANDATE_STATUS[m.status] ?? null : null;
  });

  /** « Appartement · 120 m² · 4 pièces ». */
  readonly goodLine = computed(() => {
    const p = this.sheet()?.property;
    if (!p) return '';
    return [categoryLabel(p.category), p.surface ? `${String(p.surface).replace('.', ',')} m²` : '', p.rooms ? `${p.rooms} ${p.rooms > 1 ? 'pièces' : 'pièce'}` : '']
      .filter(Boolean).join(' · ');
  });

  readonly goodFacts = computed<Fact[]>(() => {
    const p = this.sheet()?.property;
    if (!p) return [];
    const figure = this.type().keyFigure;
    const price = formatAnnoncePrice(p);
    const place = [p.district, p.city].filter(Boolean).join(', ');
    return [
      { label: figure?.label ?? 'Prix', value: p.price != null && price ? (figure?.perMonth ? `${price} par mois` : price) : '' },
      { label: 'Secteur', value: place },
      { label: 'Adresse', value: p.address ?? '' },
    ].filter(f => f.value);
  });

  readonly mandateFacts = computed<Fact[]>(() => {
    const s = this.sheet();
    const m = s?.mandate;
    if (!m) return [];
    const land = { label: 'Titre foncier', value: s?.property?.landTitleNumber || 'Non renseigné' };
    if (m.origin !== 'ATLAS') return [{ label: 'Type', value: ORIGIN[m.origin] ?? 'Hors Atlas' }, land];
    return [
      { label: 'Type', value: m.mandateType ? MANDATE_TYPE_LABELS[m.mandateType] ?? m.mandateType : 'Non renseigné' },
      { label: 'Durée', value: m.durationMonths ? `${m.durationMonths} mois` : 'Non renseignée' },
      { label: 'Échéance', value: day(m.endsAt) || (m.signedAt ? 'Non renseignée' : 'Fixée à la signature') },
      { label: 'Honoraires', value: m.commissionKind && m.commissionValue != null
        ? commissionLabel(m.commissionKind, m.commissionValue, m.commissionPayer ?? undefined) : 'Non renseignés' },
      land,
    ];
  });

  /** « En ligne · 2 400 000 MAD ». */
  listingLine(l: DossierMandateListing): string {
    return [annonceStatusLabel(l.status), l.price != null ? formatAnnoncePrice(l) : ''].filter(Boolean).join(' · ');
  }
}

/**
 * Colonne de droite de la fiche d'un mandat : les clients de l'agence pour ce bien, lus sur
 * l'appariement de son annonce en ligne. Sans annonce en ligne, la carte le dit (CA-CRM-20).
 */
@Component({
  selector: 'app-dossier-mandate-clients',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AnnonceBuyerMatchesComponent, DsCardComponent],
  template: `
    @if (sheet()?.matchAnnonceId; as annonceId) {
      <app-annonce-buyer-matches [annonceId]="annonceId" [seeker]="seeker()"></app-annonce-buyer-matches>
    } @else if (sheet()) {
      <ds-card [pad]="true" elevation="xs">
        <section class="mc" aria-labelledby="mc-title">
          <h2 class="mc-title" id="mc-title">{{ title() }}</h2>
          <p class="mc-text">Publiez d’abord l’annonce : les {{ seeker().many }} de l’agence se rapprochent d’un bien en ligne.</p>
          @if (sheet()!.listings[0]; as l) {
            <a class="mc-link" [routerLink]="['/pro/annonces', l.id]">Ouvrir l’annonce</a>
          }
        </section>
      </ds-card>
    }
  `,
  styles: [`
    :host { display: block; min-width: 0; }
    .mc { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .mc-title { margin: 0; font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .mc-text { margin: 0; font-size: 14px; line-height: 1.5; color: var(--ds-text-muted); }
    .mc-link { align-self: flex-start; font-size: 14px; font-weight: 600; color: var(--ds-marine); }
    .mc-link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
  `],
})
export class DossierMandateClientsComponent {
  readonly sheet = input<DossierMandateSheet | null>(null);
  readonly type = input.required<DossierType>();

  readonly seeker = computed(() => mandateSeeker(this.type()));
  readonly title = computed(() => {
    const many = this.seeker().many;
    return `${many.charAt(0).toUpperCase()}${many.slice(1)} pour ce bien`;
  });
}
