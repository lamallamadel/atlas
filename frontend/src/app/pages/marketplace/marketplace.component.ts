import { categoryLabel } from '../../utils/annonce-referentials';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, OnInit, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSkeletonComponent, DsTabsComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsTab } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { MANDATE_STATUS, MandateView } from '../../services/mandate-api.service';
import { AgencyProposal, AgencyRequest, AgencySettings, AgencyVerification, MarketplaceApiService } from '../../services/marketplace-api.service';
import { Tag, awaitsAnswer, buyersLabel, propertyPlace, propertyPrice, propertyTitle, proposalTag, requestTag, termsLabel } from '../../utils/marketplace-view';
import { AgencyVerificationPanelComponent } from './agency-verification-panel.component';
import { MarketplaceAnswerComponent } from './marketplace-answer.component';
import { MarketplaceMandateComponent } from './marketplace-mandate.component';
import { MarketplaceProposalComponent } from './marketplace-proposal.component';
import { MarketplaceRequestComponent } from './marketplace-request.component';
import { MarketplaceThreadComponent } from './marketplace-thread.component';

export type MarketTab = 'bourse' | 'directes' | 'propositions' | 'mandats';

/** Le paramètre d'adresse qui porte la ligne ouverte dans chaque onglet. */
const ID_PARAM: Record<MarketTab, 'demande' | 'proposition' | 'mandat'> = {
  bourse: 'demande', directes: 'demande', propositions: 'proposition', mandats: 'mandat',
};

const EMPTY: Record<MarketTab, { icon: string; title: string; text: string }> = {
  bourse: { icon: 'target', title: 'Aucune demande dans vos zones', text: 'Vous serez prévenu dès qu’un propriétaire y cherche une agence.' },
  directes: { icon: 'target', title: 'Aucune demande directe', text: 'Les propriétaires qui choisissent votre agence arrivent ici.' },
  propositions: { icon: 'send', title: 'Aucune proposition envoyée', text: 'Répondez à une demande de la bourse : vos propositions et les échanges sont gardés ici.' },
  mandats: { icon: 'check', title: 'Pas encore de mandat', text: 'Les propositions acceptées par un propriétaire deviennent des mandats.' },
};

/** Sous cette largeur, une chose à la fois : la liste, puis le détail (même seuil que la feuille de style). */
const NARROW = '(max-width: 1023px)';

interface Row { id: number; title: string; place: string; main: string; aside: string; tag: Tag }

/**
 * Bourse aux mandats, côté agence (cas d'usage n°1) : la liste à gauche, la ligne choisie à côté,
 * et la réponse sans changer de page. L'adresse porte l'onglet et la ligne ouverte.
 */
@Component({
  selector: 'app-marketplace',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsSkeletonComponent, DsTabsComponent, PageHeaderComponent,
    AgencyVerificationPanelComponent, MarketplaceAnswerComponent, MarketplaceMandateComponent, MarketplaceProposalComponent,
    MarketplaceRequestComponent, MarketplaceThreadComponent,
  ],
  templateUrl: './marketplace.component.html',
  styleUrls: ['./marketplace.component.scss'],
})
export class MarketplaceComponent implements OnInit {
  private readonly api = inject(MarketplaceApiService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly toast = inject(DsToastService);
  private readonly params = toSignal(this.route.queryParamMap, { requireSync: true });
  private readonly detail = viewChild<ElementRef<HTMLElement>>('detail');

  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly settings = signal<AgencySettings | null>(null);
  readonly market = signal<AgencyRequest[]>([]);
  readonly direct = signal<AgencyRequest[]>([]);
  readonly proposals = signal<AgencyProposal[]>([]);
  readonly mandates = signal<MandateView[]>([]);
  readonly blocked = signal<{ title: string; text: string } | null>(null);
  /** Agence non vérifiée : chemin de vérification à la place de la bourse. */
  readonly verification = signal<AgencyVerification | null>(null);
  /** Vérification retirée : l'agence garde ses mandats en cours, sans la bourse. */
  readonly mandatesOnly = signal(false);
  readonly narrow = signal(false);
  /** Onglet d'arrivée sans rien dans l'adresse : ce qui attend une réponse d'abord. */
  private readonly home = signal<MarketTab>('bourse');

  readonly tab = computed<MarketTab>(() => {
    if (this.mandatesOnly()) return 'mandats';
    const p = this.params();
    const asked = p.get('onglet') as MarketTab | null;
    if (asked && asked in ID_PARAM) return asked;
    if (p.has('mandat')) return 'mandats';
    if (p.has('proposition')) return 'propositions';
    if (p.has('demande')) return this.direct().some(r => r.id === Number(p.get('demande'))) ? 'directes' : 'bourse';
    return this.home();
  });
  private readonly askedId = computed(() => Number(this.params().get(ID_PARAM[this.tab()])) || null);

  private readonly items = computed<{ id: number }[]>(() => {
    switch (this.tab()) {
      case 'bourse': return this.market();
      case 'directes': return this.direct();
      case 'propositions': return this.proposals();
      case 'mandats': return this.mandates();
    }
  });
  /** Sur téléphone, rien n'est ouvert d'office : ouvrir une proposition marque ses messages comme lus. */
  readonly selectedId = computed(() => {
    const asked = this.askedId();
    const items = this.items();
    if (asked && items.some(i => i.id === asked)) return asked;
    return this.narrow() ? null : items[0]?.id ?? null;
  });
  readonly opened = computed(() => this.askedId() !== null && this.selectedId() === this.askedId());

  readonly request = computed(() => {
    const t = this.tab();
    const list = t === 'bourse' ? this.market() : t === 'directes' ? this.direct() : [];
    return list.find(r => r.id === this.selectedId()) ?? null;
  });
  readonly proposal = computed(() => (this.tab() === 'propositions' ? this.proposals().find(p => p.id === this.selectedId()) ?? null : null));
  readonly mandate = computed(() => (this.tab() === 'mandats' ? this.mandates().find(m => m.id === this.selectedId()) ?? null : null));

  readonly rows = computed<Row[]>(() => {
    switch (this.tab()) {
      case 'bourse': return this.market().map(requestRow);
      case 'directes': return this.direct().map(requestRow);
      case 'propositions': return this.proposals().map(proposalRow);
      case 'mandats': return this.mandates().map(mandateRow);
    }
  });
  readonly empty = computed(() => EMPTY[this.tab()]);
  readonly detailLabel = computed(() => (this.tab() === 'mandats' ? 'Mandat choisi' : this.tab() === 'propositions' ? 'Proposition choisie' : 'Demande choisie'));
  readonly listTitle = computed(() => {
    const n = this.rows().length;
    const s = n > 1 ? 's' : '';
    switch (this.tab()) {
      case 'bourse': return `${n} demande${s} dans vos zones`;
      case 'directes': return n > 1 ? `${n} propriétaires vous ont choisi` : '1 propriétaire vous a choisi';
      case 'propositions': return `${n} proposition${s}`;
      case 'mandats': return `${n} mandat${s}`;
    }
  });

  /** Les nombres disent ce qui attend l'agence, pas le total. */
  readonly tabs = computed<DsTab[]>(() => this.allTabs().filter(t => !this.mandatesOnly() || t.value === 'mandats'));
  private readonly allTabs = computed<DsTab[]>(() => [
    { value: 'bourse', label: 'Bourse', badge: this.market().filter(awaitsAnswer).length || undefined },
    { value: 'directes', label: 'Demandes directes', badge: this.direct().filter(awaitsAnswer).length || undefined },
    { value: 'propositions', label: 'Mes propositions', badge: this.proposals().reduce((n, p) => n + (p.unread || 0), 0) || undefined },
    { value: 'mandats', label: 'Mandats', badge: this.mandates().filter(m => m.status === 'MANDATE_PENDING_SIGNATURE').length || undefined },
  ]);

  readonly incomplete = computed(() => { const s = this.settings(); return !!s && (!s.zones.length || !s.displayName); });
  readonly intro = computed(() => {
    const names = [...new Set((this.settings()?.zones ?? []).map(z => z.district || z.city))];
    if (!names.length) return 'Des propriétaires cherchent une agence pour vendre ou louer leur bien.';
    const shown = names.length > 4 ? [...names.slice(0, 3), `${names.length - 3} autres zones`] : names;
    const list = shown.length > 1 ? `${shown.slice(0, -1).join(', ')} et ${shown[shown.length - 1]}` : shown[0];
    return `Des propriétaires cherchent une agence. Vos zones : ${list}.`;
  });

  constructor() {
    const media = typeof window !== 'undefined' && window.matchMedia ? window.matchMedia(NARROW) : null;
    if (media) {
      this.narrow.set(media.matches);
      const follow = (e: MediaQueryListEvent) => this.narrow.set(e.matches);
      media.addEventListener?.('change', follow);
      inject(DestroyRef).onDestroy(() => media.removeEventListener?.('change', follow));
    }
    // Lien d'une alerte vers une ligne absente des listes : close, hors zone, ou suivie par un collègue.
    effect(() => {
      const asked = this.askedId();
      const known = this.items().some(i => i.id === asked);
      if (this.loading() || !(this.settings()?.verified || this.mandatesOnly()) || this.failed() || !asked || known) return;
      untracked(() => this.fetchMissing(this.tab(), asked));
    });
  }

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.settings().subscribe({
      next: s => {
        this.settings.set(s);
        if (s.verified) {
          this.loadLists();
          return;
        }
        this.loadOwnMandates();
        // Chemin de vérification plutôt qu'un refus sec ; à défaut, le message d'origine.
        this.api.verification().subscribe({
          next: v => this.verification.set(v),
          error: () => this.blocked.set({
            title: 'Votre agence n’est pas encore vérifiée',
            text: 'La bourse aux mandats est réservée aux agences vérifiées par Atlas. Complétez votre profil et vos zones, puis demandez la vérification.',
          }),
        });
      },
      error: err => {
        this.loading.set(false);
        this.blocked.set(err?.status === 403
          ? { title: 'Module non activé', text: 'La bourse aux mandats n’est pas activée pour votre agence.' }
          : { title: 'Bourse indisponible', text: serverMessage(err, 'Réessayez dans un instant.') });
      },
    });
  }

  private loadOwnMandates(): void {
    this.api.mandates().subscribe({
      next: list => { this.mandates.set(list); this.mandatesOnly.set(list.length > 0); this.loading.set(false); },
      error: () => { this.loading.set(false); this.failed.set(true); },
    });
  }

  private loadLists(): void {
    forkJoin({ market: this.api.market(), direct: this.api.direct(), proposals: this.api.proposals(), mandates: this.api.mandates() }).subscribe({
      next: l => {
        this.market.set(l.market);
        this.direct.set(l.direct);
        this.proposals.set(l.proposals);
        this.mandates.set(l.mandates);
        this.home.set(l.direct.some(awaitsAnswer) ? 'directes' : 'bourse');
        this.loading.set(false);
      },
      error: () => { this.loading.set(false); this.failed.set(true); },
    });
  }

  private fetchMissing(tab: MarketTab, id: number): void {
    if (ID_PARAM[tab] !== 'demande') {
      this.gone(tab === 'mandats' ? 'Ce mandat n’est pas visible pour vous.' : 'Cette proposition est suivie par un collègue.');
      return;
    }
    this.api.request(id).subscribe({
      next: r => {
        const p = r.myProposal;
        if (p && this.proposals().some(x => x.id === p.id)) this.go({ onglet: 'propositions', proposition: p.id }, true);
        else if (r.direct) this.direct.update(l => [r, ...l.filter(x => x.id !== r.id)]);
        else this.market.update(l => [r, ...l.filter(x => x.id !== r.id)]);
      },
      error: () => this.gone('Cette demande n’est plus ouverte à votre agence.'),
    });
  }

  private gone(message: string): void {
    this.toast.info(message);
    this.go({ onglet: this.tab() }, true);
  }

  selectTab(tab: MarketTab): void {
    this.go({ onglet: tab }, true);
  }

  open(id: number): void {
    const tab = this.tab();
    // Sur téléphone, « Retour » du navigateur ramène à la liste.
    this.go({ onglet: tab, [ID_PARAM[tab]]: id }, !this.narrow());
    if (this.narrow()) setTimeout(() => this.detail()?.nativeElement.focus());
  }

  close(): void {
    this.go({ onglet: this.tab() }, true);
  }

  private go(queryParams: Record<string, string | number>, replaceUrl: boolean): void {
    this.router.navigate([], { relativeTo: this.route, queryParams, replaceUrl });
  }

  isMine(r: AgencyRequest): boolean {
    return this.proposals().some(p => p.id === r.myProposal?.id);
  }

  onAnswered(e: { request: AgencyRequest; declined: boolean }): void {
    this.replaceRequest(e.request);
    const p = e.request.myProposal;
    if (p) this.proposals.update(l => (l.some(x => x.id === p.id) ? l.map(x => (x.id === p.id ? p : x)) : [p, ...l]));
  }

  onWithdrawn(p: AgencyProposal): void {
    this.proposals.update(l => l.map(x => (x.id === p.id ? p : x)));
    const of = (r: AgencyRequest) => (r.myProposal?.id === p.id ? { ...r, myProposal: p } : r);
    this.market.update(l => l.map(of));
    this.direct.update(l => l.map(of));
  }

  onRead(proposalId: number): void {
    this.proposals.update(l => l.map(p => (p.id === proposalId && p.unread ? { ...p, unread: 0 } : p)));
  }

  onMandate(m: MandateView): void {
    this.mandates.update(l => l.map(x => (x.id === m.id ? m : x)));
  }

  private replaceRequest(r: AgencyRequest): void {
    this.market.update(l => l.map(x => (x.id === r.id ? r : x)));
    this.direct.update(l => l.map(x => (x.id === r.id ? r : x)));
  }
}

function requestRow(r: AgencyRequest): Row {
  return { id: r.id, title: propertyTitle(r), place: propertyPlace(r), main: propertyPrice(r), aside: buyersLabel(r.compatibleBuyers), tag: requestTag(r) };
}

function proposalRow(p: AgencyProposal): Row {
  const aside = p.unread ? `${p.unread} message${p.unread > 1 ? 's' : ''}` : `Le ${shortDay(p.createdAt)}`;
  return { id: p.id, title: propertyTitle(p), place: propertyPlace(p), main: propertyPrice(p), aside, tag: proposalTag(p.status) };
}

function mandateRow(m: MandateView): Row {
  const o = m.owner;
  const place = o ? [categoryLabel(o.propertyType), o.district || o.city].filter(Boolean).join(', ') : 'Mandat terminé';
  return {
    id: m.id, title: o?.name || `Mandat n° ${m.id}`, place, main: termsLabel(m),
    aside: `Fin le ${shortDay(m.endsAt)}`, tag: MANDATE_STATUS[m.status] ?? { label: m.status, status: 'neutral' },
  };
}

function shortDay(iso: string): string {
  return new Date(iso).toLocaleDateString('fr-FR', { day: 'numeric', month: 'long' });
}
