import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';
import { Location } from '@angular/common';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsBadgeComponent, DsIconComponent } from '../../../design-system';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { AgencyPage, Listing, PortailService, telHref, websiteLabel } from '../../../services/portail.service';
import { PortalAssistantService } from '../../../services/portal-assistant.service';
import { PortalAssistantComponent } from '../assistant/portal-assistant.component';
import { ThemeService } from '../../../services/theme.service';
import { agencyThemeVars } from '../../../utils/agency-theme';

/** Annonces chargées par « Afficher plus ». */
const PAGE = 9;

/**
 * Page publique d'une agence (lot 4) : logo, coordonnées, présentation et toutes ses annonces
 * publiées. Adresse /agences/<nom>-<clé> : seule la clé compte, l'adresse se met à jour si
 * l'agence a été renommée.
 */
@Component({
  selector: 'app-agency-page',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, TranslatePipe, DsBadgeComponent, DsIconComponent, PortalAssistantComponent],
  template: `
    <div class="ag-page" [style]="brandVars()">
      @if (page(); as p) {
        <header class="ag-head">
          @if (p.agency.logoUrl) {
            <img class="ag-logo" [src]="p.agency.logoUrl" alt="" width="96" height="96" />
          } @else {
            <div class="ag-logo ag-logo--initials" aria-hidden="true">{{ initials(p.agency.name) }}</div>
          }
          <div class="ag-id">
            <p class="ag-eyebrow">{{ 'Agence immobilière' | t }}</p>
            <h1 class="ag-name" dir="auto">{{ p.agency.name }}</h1>
            <div class="ag-facts">
              @if (p.agency.verified) {
                <ds-badge status="active" size="sm">{{ 'Agence vérifiée' | t }}</ds-badge>
              }
              @if (p.agency.location) {
                <span class="ag-fact"><ds-icon name="map-pin" [size]="16"></ds-icon><bdi>{{ p.agency.location }}</bdi></span>
              }
              @if (p.reviews > 0 && p.rating !== null) {
                <span class="ag-fact"><ds-icon name="star" [size]="16"></ds-icon>{{ (p.reviews > 1 ? '{r}/5 · {n} avis vérifiés' : '{r}/5 · {n} avis vérifié') | t: { r: rating(p.rating), n: p.reviews } }}</span>
              }
            </div>
          </div>
        </header>

        @if (p.agency.phone || p.agency.email || p.agency.website) {
          <ul class="ag-contact" [attr.aria-label]="contactLabel | t">
            @if (p.agency.phone) {
              <li><a class="at-btn at-btn-primary" [href]="tel(p.agency.phone)"><ds-icon name="phone" [size]="16"></ds-icon>{{ 'Appeler' | t }} <bdi>{{ p.agency.phone }}</bdi></a></li>
            }
            @if (p.agency.email) {
              <li><a class="at-btn at-btn-secondary" [href]="'mailto:' + p.agency.email"><ds-icon name="mail" [size]="16"></ds-icon><bdi>{{ p.agency.email }}</bdi></a></li>
            }
            @if (p.agency.website) {
              <li><a class="at-btn at-btn-secondary" [href]="p.agency.website" target="_blank" rel="noopener noreferrer"><ds-icon name="globe" [size]="16"></ds-icon><bdi>{{ site(p.agency.website) }}</bdi></a></li>
            }
          </ul>
        }

        @if (p.description || p.languages.length || p.transactions.length || p.zones.length) {
          <section class="ag-about" aria-labelledby="ag-about-title">
            <h2 id="ag-about-title" class="ag-h2">{{ 'Présentation' | t }}</h2>
            @if (p.description) {
              <p class="ag-desc" dir="auto">{{ p.description }}</p>
            }
            <dl class="ag-specs">
              @if (p.transactions.length) {
                <div><dt>{{ 'Activité' | t }}</dt><dd>{{ transactions(p.transactions) }}</dd></div>
              }
              @if (p.zones.length) {
                <div><dt>{{ 'Secteurs' | t }}</dt><dd>{{ zones(p) }}</dd></div>
              }
              @if (p.languages.length) {
                <div><dt>{{ 'Langues parlées' | t }}</dt><dd>{{ languages(p.languages) }}</dd></div>
              }
            </dl>
          </section>
        }

        <section class="ag-listings" aria-labelledby="ag-listings-title">
          <h2 id="ag-listings-title" class="ag-h2">
            {{ (total() > 1 ? '{n} annonces en ligne' : (total() === 1 ? '1 annonce en ligne' : 'Aucune annonce en ligne')) | t: { n: total() } }}
          </h2>
          @if (listings().length) {
            <ul class="ag-grid" role="list">
              @for (l of listings(); track l.id) {
                <li>
                  <a class="ag-card" [routerLink]="['/annonces', l.id]">
                    <div class="ag-card-img">
                      <img [src]="l.imgs[0]" alt="" loading="lazy" width="360" height="220" />
                      <span class="ag-tx" [class.ag-tx--rent]="l.tx === 'location'">{{ (l.tx === 'vente' ? 'Vente' : 'Location') | t }}</span>
                    </div>
                    <div class="ag-card-body">
                      <span class="ag-price">{{ price(l) }}</span>
                      <span class="ag-title">{{ l.title }}</span>
                      <span class="ag-where"><ds-icon name="map-pin" [size]="16"></ds-icon>{{ l.zone ? l.zone + (', ' | t) : '' }}{{ l.city | t }}</span>
                      <span class="ag-meta"><ds-icon name="maximize" [size]="16"></ds-icon><bdi>{{ l.surface }} m²</bdi>
                        @if (l.pieces) {
                          <ds-icon name="home" [size]="16"></ds-icon>{{ (l.pieces > 1 ? '{n} pièces' : '{n} pièce') | t: { n: l.pieces } }}
                        }
                      </span>
                    </div>
                  </a>
                </li>
              }
            </ul>
            @if (listings().length < total()) {
              <button type="button" class="at-btn at-btn-secondary ag-more" [disabled]="loading()" (click)="more()">
                {{ (loading() ? "Chargement…" : "Afficher plus d'annonces") | t }}
              </button>
            }
          } @else if (!loading()) {
            <p class="ag-empty">{{ "Cette agence n'a pas d'annonce en ligne pour le moment. Contactez-la pour connaître ses biens." | t }}</p>
          }
        </section>
      } @else if (notFound()) {
        <h1 class="ag-name">{{ 'Agence introuvable' | t }}</h1>
        <p class="ag-empty" role="alert">{{ 'Ce lien ne correspond à aucune agence sur Atlas.' | t }}</p>
        <a class="ag-back" routerLink="/recherche">{{ 'Rechercher un bien' | t }}</a>
      }
    </div>
    @if (assistantHere()) {
      <app-portal-assistant [listing]="null"></app-portal-assistant>
    }
  `,
  styles: [`
    .ag-page { max-width: 1120px; margin: 0 auto; padding: var(--ds-space-10) var(--ds-space-6) var(--ds-space-12); display: flex; flex-direction: column; gap: var(--ds-space-8); }
    .ag-head { display: flex; align-items: center; gap: var(--ds-space-6); }
    .ag-logo { width: 96px; height: 96px; flex: none; object-fit: contain; padding: var(--ds-space-2); border-radius: var(--ds-radius-lg); border: 1px solid var(--ds-border); background: var(--ds-surface); }
    .ag-logo--initials { display: flex; align-items: center; justify-content: center; padding: 0; background: var(--ds-marine); color: var(--ds-text-inverse); font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); font-weight: 700; border: none; }
    .ag-id { min-width: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .ag-eyebrow { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 1.2px; text-transform: uppercase; color: var(--ds-text-muted); }
    .ag-name { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); line-height: 1.15; color: var(--ds-marine); overflow-wrap: anywhere; }
    .ag-facts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2) var(--ds-space-4); }
    .ag-fact { display: inline-flex; align-items: center; gap: var(--ds-space-1); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ag-contact { display: flex; flex-wrap: wrap; gap: var(--ds-space-3); margin: 0; padding: 0; list-style: none; }
    .ag-contact a { gap: var(--ds-space-2); text-decoration: none; }
    .ag-h2 { margin: 0 0 var(--ds-space-4); font-family: var(--ds-font-display); font-size: var(--ds-text-xl); color: var(--ds-text); }
    .ag-about { padding: var(--ds-space-6); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-xl); background: var(--ds-surface); }
    .ag-desc { margin: 0 0 var(--ds-space-5); max-width: 70ch; color: var(--ds-text); line-height: 1.6; white-space: pre-line; }
    .ag-specs { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--ds-space-4); margin: 0; }
    .ag-specs dt { font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.6px; text-transform: uppercase; color: var(--ds-text-muted); }
    .ag-specs dd { margin: var(--ds-space-1) 0 0; color: var(--ds-text); }
    .ag-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--ds-space-5); margin: 0; padding: 0; list-style: none; }
    .ag-card { display: flex; flex-direction: column; align-items: stretch; justify-content: flex-start; text-align: start; height: 100%; min-height: 0 !important; padding: 0 !important; overflow: hidden; color: inherit; text-decoration: none; background: var(--ds-surface); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-xl); transition: box-shadow 0.2s, transform 0.2s; }
    .ag-card:hover { box-shadow: var(--ds-shadow-lg); transform: translateY(-3px); }
    .ag-card:focus-visible { outline: 2px solid var(--ds-primary); outline-offset: 2px; }
    .ag-card-img { position: relative; aspect-ratio: 16 / 10; overflow: hidden; }
    .ag-card-img img { width: 100%; height: 100%; object-fit: cover; }
    .ag-tx { position: absolute; top: var(--ds-space-3); inset-inline-start: var(--ds-space-3); padding: var(--ds-space-1) var(--ds-space-3); border-radius: var(--ds-radius-pill); background: var(--ds-marine); color: var(--ds-text-inverse); font-size: var(--ds-text-xs); font-weight: 700; letter-spacing: 0.06em; text-transform: uppercase; }
    .ag-tx--rent { background: var(--ds-success); }
    .ag-card-body { display: flex; flex-direction: column; gap: var(--ds-space-1); padding: var(--ds-space-4) var(--ds-space-5) var(--ds-space-5); }
    .ag-price { font-family: var(--ds-font-display); font-size: var(--ds-text-xl); font-weight: 700; color: var(--ds-marine); }
    .ag-title { font-weight: 600; color: var(--ds-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .ag-where, .ag-meta { display: inline-flex; align-items: center; flex-wrap: wrap; gap: var(--ds-space-1) var(--ds-space-2); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .ag-more { align-self: center; margin-top: var(--ds-space-6); }
    .ag-listings { display: flex; flex-direction: column; }
    .ag-empty { margin: 0; color: var(--ds-text-muted); }
    .ag-back { align-self: flex-start; font-weight: 600; color: var(--ds-marine); }
    :host-context([data-theme='dark']) .ag-name, :host-context(.dark-theme) .ag-name,
    :host-context([data-theme='dark']) .ag-price, :host-context(.dark-theme) .ag-price,
    :host-context([data-theme='dark']) .ag-back, :host-context(.dark-theme) .ag-back { color: var(--ds-text); }
    @media (max-width: 960px) { .ag-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 600px) {
      .ag-page { padding: var(--ds-space-6) var(--ds-space-4) var(--ds-space-10); gap: var(--ds-space-6); }
      .ag-head { flex-direction: column; align-items: flex-start; gap: var(--ds-space-4); }
      .ag-logo { width: 72px; height: 72px; }
      .ag-name { font-size: var(--ds-text-2xl); }
      .ag-grid { grid-template-columns: minmax(0, 1fr); }
      .ag-contact li, .ag-contact a { width: 100%; justify-content: center; }
    }
  `],
})
export class AgencyPageComponent implements OnInit {
  private readonly portail = inject(PortailService);
  private readonly route = inject(ActivatedRoute);
  private readonly location = inject(Location);
  private readonly title = inject(Title);
  private readonly i18n = inject(PortalI18nService);

  readonly page = signal<AgencyPage | null>(null);
  private readonly dark = toSignal(inject(ThemeService).currentTheme$.pipe(map((t) => t === 'dark')), { initialValue: false });
  /** Marque blanche (SF-13) : la page prend les couleurs de l'agence, en thème clair. */
  readonly brandVars = computed(() => {
    const a = this.page()?.agency;
    return !a || this.dark() ? null : agencyThemeVars(a.brandColor, a.accentColor);
  });
  private readonly assistant = toSignal(inject(PortalAssistantService).config());
  /**
   * Sur le domaine propre d'une agence, l'accueil est cette page (SF-13) : elle porte donc
   * l'assistant de l'agence (SF-33, EX-AGT-041). Sur le portail commun, non : l'assistant du
   * portail y citerait les annonces des autres agences, sur la page d'une seule.
   */
  readonly assistantHere = computed(() => {
    const c = this.assistant();
    const key = this.page()?.agency.key;
    return !!c?.enabled && c.mode === 'AGENCY' && !!key && c.agencyKey === key;
  });
  readonly notFound = signal(false);
  readonly listings = signal<Listing[]>([]);
  readonly total = signal(0);
  readonly loading = signal(false);
  readonly contactLabel = "Contacter l'agence";
  private slug = '';
  private nextPage = 0;

  ngOnInit(): void {
    this.route.paramMap.subscribe(params => {
      this.slug = params.get('slug') ?? '';
      this.page.set(null);
      this.notFound.set(false);
      this.listings.set([]);
      this.total.set(0);
      this.nextPage = 0;
      this.portail.agencyPage(this.slug).subscribe({
        next: p => {
          this.page.set(p);
          this.title.setTitle(`${p.agency.name} — Atlas Immobilier`);
          // Agence renommée depuis le lien : l'adresse affichée suit, sans recharger la page.
          if (p.path && this.location.path() !== p.path) {
            this.location.replaceState(p.path);
          }
          this.more();
        },
        error: () => this.notFound.set(true),
      });
    });
  }

  more(): void {
    if (this.loading()) return;
    this.loading.set(true);
    this.portail.agencyListings(this.slug, this.nextPage, PAGE).subscribe({
      next: res => {
        this.listings.update(list => [...list, ...res.content]);
        this.total.set(res.totalElements);
        this.nextPage++;
        this.loading.set(false);
      },
      error: () => this.loading.set(false),
    });
  }

  price(l: Listing): string { return this.portail.formatPrice(l.price, l.tx); }
  tel(phone: string): string { return telHref(phone); }
  site(url: string): string { return websiteLabel(url); }
  /** Note sur 5 à une décimale : « 4,5 » (virgule en français, point en arabe). */
  rating(r: number): string {
    const fixed = (Math.round(r * 10) / 10).toString();
    return this.i18n.isArabic() ? fixed : fixed.replace('.', ',');
  }

  initials(name: string): string {
    return PortailService.initials(name) || name.trim().slice(0, 2).toUpperCase();
  }

  transactions(codes: string[]): string {
    const labels: Record<string, string> = { SALE: 'Vente', RENT: 'Location' };
    return codes.map(c => this.i18n.t(labels[c] ?? c)).join(' · ');
  }

  languages(list: string[]): string {
    return list.map(l => l.charAt(0).toLocaleUpperCase('fr-FR') + l.slice(1)).join(', ');
  }

  /** « Tanger : Malabata, Marshan · Tétouan » */
  zones(p: AgencyPage): string {
    const byCity = new Map<string, string[]>();
    for (const z of p.zones) {
      const districts = byCity.get(z.city) ?? [];
      if (z.district) districts.push(z.district);
      byCity.set(z.city, districts);
    }
    return [...byCity.entries()]
      .map(([city, d]) => (d.length ? `${this.i18n.t(city)} : ${d.join(', ')}` : this.i18n.t(city)))
      .join(' · ');
  }
}
