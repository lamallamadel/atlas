import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { AuthService } from '../services/auth.service';
import { FeatureService } from '../services/feature.service';
import { BuyerInboxResponse, waitingCount } from '../services/buyer-inbox-api.service';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';
import type { DsIconName } from '../design-system';
import { REFERRAL_ENABLED } from '../services/referral-api.service';
import { AGENT_FEATURES } from '../services/agents-api.service';

/** Ce qui décide de l'affichage d'une entrée. */
export interface NavContext {
  agencyMember: boolean;
  manager: boolean;
  admin: boolean;
  superAdmin: boolean;
  /** Équipe Atlas, vérifications et modération (SF-26). */
  moderator?: boolean;
  /** Comptable de l'agence sans autre rôle (SF-25) : seulement les entrées `accountant`. */
  accountant?: boolean;
  hasCoop: boolean;
  /** Agence vérifiée par Atlas : sans cela, un agent ne peut rien faire dans la bourse. */
  agencyVerified?: boolean;
  hasB2bDemos: boolean;
  /** Parrainage (SF-14) allumé : suivi des parrainages pour l'équipe Atlas. */
  referral?: boolean;
  feature: (key: string) => boolean;
}

export type NavBadge = 'dossiers' | 'relances' | 'validations';

export interface NavItem {
  id: string;
  /** Même texte dans le menu, l'infobulle, le nom accessible, la palette et le titre de la page. */
  label: string;
  route: string;
  icon: DsIconName;
  /** Ce que l'on y trouve : infobulle et description dans la palette de commandes. */
  hint: string;
  keywords?: string[];
  shortcut?: string;
  badge?: NavBadge;
  visible?: (c: NavContext) => boolean;
  /** Proposée au comptable seul (SF-25) ; il ne voit aucune autre entrée. */
  accountant?: boolean;
}

export interface NavGroup {
  id: string;
  /** Pas de titre pour l'entrée de tête. */
  label: string | null;
  items: NavItem[];
}

const manager = (c: NavContext) => c.manager;
const admin = (c: NavContext) => c.admin;
const platform = (c: NavContext) => c.superAdmin;
const member = (c: NavContext) => c.agencyMember;

/**
 * Menu de l'espace Pro, organisé autour du travail de l'agence : d'abord la journée, puis les
 * objets métier, puis l'analyse, la configuration et la plateforme. Une seule définition pour la
 * barre latérale, le tiroir mobile et la palette de commandes. Les adresses sont celles de
 * l'espace Pro ; les anciennes (/dashboard, /reports…) continuent de rediriger.
 */
export const NAV_GROUPS: NavGroup[] = [
  {
    id: 'home',
    label: null,
    items: [
      { id: 'accueil', label: 'Accueil', route: '/pro/dashboard', icon: 'home', hint: 'Indicateurs, derniers dossiers et actions rapides', keywords: ['tableau de bord', 'dashboard', 'home'], shortcut: 'g+h' },
      { id: 'assistant', label: 'Atlas IA', route: '/pro/assistant', icon: 'sparkle', hint: 'L’assistant : questions, relances préparées, à traiter aujourd’hui', keywords: ['assistant', 'ia', 'intelligence artificielle', 'atlas ia', 'chat'], visible: (c) => c.agencyMember && c.feature('module.assistant') },
    ],
  },
  {
    id: 'activite',
    label: 'Activité',
    items: [
      { id: 'relances', label: 'Relances et visites', route: '/pro/relances', icon: 'clock', hint: 'Les clients qui attendent une réponse et les visites à planifier', keywords: ['relances', 'visites', 'réponses', 'clients'], badge: 'relances', visible: member },
      { id: 'validations', label: 'Passages à valider', route: '/pro/validations', icon: 'check', hint: 'Les changements de statut demandés par les agents', keywords: ['validation', 'approbation', 'statut', 'manager'], badge: 'validations', visible: manager },
      { id: 'agenda', label: 'Agenda', route: '/pro/calendar', icon: 'calendar', hint: 'Vos rendez-vous et visites', keywords: ['calendrier', 'rendez-vous', 'rdv', 'calendar'], shortcut: 'g+c' },
      { id: 'reunions', label: 'Atlas Meeting', route: '/pro/reunions', icon: 'video', hint: 'Réunions d’équipe, absences et comptes rendus', keywords: ['réunion', 'meeting', 'absence', 'congé', 'visio', 'équipe'], visible: (c) => c.agencyMember && c.feature('module.meeting') },
      { id: 'taches', label: 'Tâches', route: '/pro/tasks', icon: 'tasks', hint: 'Les autres actions à faire', keywords: ['todo', 'tasks'], shortcut: 'g+t' },
    ],
  },
  {
    id: 'immobilier',
    label: 'Immobilier',
    items: [
      { id: 'dossiers', label: 'Dossiers', route: '/pro/dossiers', icon: 'folder', hint: 'Vos dossiers clients, en cours, gagnés et perdus', keywords: ['leads', 'opportunités', 'affaires', 'clients', 'prospects'], shortcut: 'g+d', badge: 'dossiers' },
      { id: 'contacts', label: 'Contacts', route: '/pro/contacts', icon: 'users', hint: 'Vos leads, vos contacts, vos clients et leurs comptes', keywords: ['leads', 'clients', 'sociétés', 'comptes', 'personnes', 'carnet'], visible: member },
      { id: 'clients', label: 'Clients et comptes', route: '/pro/clients', icon: 'user', hint: 'Les clients de l’agence, à partir d’une affaire gagnée ou d’un mandat signé, et leurs comptes', keywords: ['clients', 'comptes', 'gestion', 'titulaires'], visible: member },
      { id: 'campagnes', label: 'Campagnes', route: '/pro/campagnes', icon: 'send', hint: 'D’où viennent vos leads, et ce qu’ils sont devenus', keywords: ['campagne', 'salon', 'origine', 'marketing'], visible: member },
      { id: 'annonces', label: 'Annonces', route: '/pro/annonces', icon: 'megaphone', hint: 'Vos annonces, leur publication et les acheteurs compatibles', keywords: ['biens', 'propriétés'], shortcut: 'g+a' },
      { id: 'bourse', label: 'Bourse aux mandats', route: '/pro/mandats', icon: 'target', hint: 'Les propriétaires qui cherchent une agence et vos propositions', keywords: ['mandats', 'propriétaires', 'propositions'], visible: (c) => c.manager || (c.agencyMember && !!c.agencyVerified) },
      { id: 'programmes', label: 'Programmes neufs', route: '/pro/programmes', icon: 'area', hint: 'Programmes, lots et réservations', keywords: ['neuf', 'promoteur', 'lots', 'réservation'], visible: (c) => c.feature('module.neuf') },
      { id: 'coop', label: 'Coop habitat', route: '/pro/coop', icon: 'building', hint: 'Les groupements d’habitat coopératif', keywords: ['coopérative', 'groupement'], visible: (c) => c.hasCoop && c.feature('module.coop_habitat') },
    ],
  },
  {
    id: 'pilotage',
    label: 'Pilotage',
    items: [
      { id: 'rapports', label: 'Rapports', route: '/pro/reports', icon: 'bars-asc', hint: 'Indicateurs de l’agence', keywords: ['kpi', 'statistiques', 'analytics'], shortcut: 'g+r', visible: manager },
      { id: 'parcours', label: 'Parcours des dossiers', route: '/pro/parcours', icon: 'filter', hint: 'Où les dossiers s’arrêtent, de l’arrivée à la signature', keywords: ['entonnoir', 'funnel', 'conversion'], visible: (c) => c.manager && c.feature('module.journey') },
      { id: 'score-leads', label: 'Score des leads', route: '/pro/score-leads', icon: 'target', hint: 'Les dossiers à traiter en premier, selon le barème de l’agence', keywords: ['score', 'priorité', 'qualification', 'points', 'barème'], visible: manager },
      { id: 'gagnes-perdus', label: 'Dossiers gagnés et perdus', route: '/pro/gagnes-perdus', icon: 'trending-up', hint: 'Pourquoi l’agence gagne et perd des dossiers', keywords: ['win', 'loss', 'perdus'], visible: (c) => c.manager && c.feature('module.win_loss') },
    ],
  },
  {
    id: 'administration',
    label: 'Administration',
    items: [
      { id: 'agents-ia', label: 'Agents IA', route: '/pro/agents-ia', icon: 'sparkle', hint: 'Les agents IA de l’agence : leur état, ce qu’ils attendent et la consommation du mois', keywords: ['agent', 'ia', 'assistant du portail', 'suivi des leads', 'estimation', 'diffusion', 'automatisation'], visible: (c) => c.manager && AGENT_FEATURES.some((k) => c.feature(k)) },
      { id: 'regles', label: 'Règles des dossiers', route: '/pro/workflow-admin', icon: 'refresh', hint: 'Étapes des dossiers et automatisations', keywords: ['workflows', 'automatisation', 'processus'], visible: admin },
      { id: 'comptabilite', label: 'Comptabilité', route: '/pro/comptabilite', icon: 'coin', hint: 'Demandes de facture à valider, factures à encaisser et envois au logiciel comptable', keywords: ['facturation', 'factures', 'honoraires', 'avoirs', 'règlements', 'odoo'], visible: (c) => c.admin && !c.superAdmin && c.feature('addon.integrations'), accountant: true },
      { id: 'envois', label: 'Suivi des envois', route: '/pro/observability', icon: 'send', hint: 'Messages en attente, délais de livraison, échecs et quotas', keywords: ['observabilité', 'monitoring', 'whatsapp', 'e-mails'], visible: admin },
    ],
  },
  {
    id: 'plateforme',
    label: 'Plateforme',
    items: [
      { id: 'a-traiter', label: 'À traiter', route: '/plateforme/a-traiter', icon: 'list', hint: 'Ce qui attend l’équipe Atlas, du plus ancien au plus récent', keywords: ['accueil', 'file', 'attente'], visible: (c) => c.superAdmin || !!c.moderator },
      { id: 'moderation', label: 'Annonces à vérifier', route: '/plateforme/moderation', icon: 'check', hint: 'Annonces de particuliers et vérifications de comptes', keywords: ['modération'], visible: (c) => c.superAdmin || !!c.moderator },
      { id: 'signalements', label: 'Annonces signalées', route: '/plateforme/signalements', icon: 'alert-circle', hint: 'Signalements des visiteurs, à écarter ou suspendre', keywords: ['signalement', 'fraude', 'suspendre'], visible: (c) => c.superAdmin || !!c.moderator },
      { id: 'organisations', label: 'Organisations', route: '/plateforme/organisations', icon: 'building', hint: 'Agences et propriétaires, à suspendre ou réactiver', keywords: ['agences', 'propriétaires', 'suspendre'], visible: platform },
      { id: 'demandes-agences', label: 'Demandes d’agences', route: '/plateforme/demandes', icon: 'inbox', hint: 'Demandes d’ouverture reçues par la page d’inscription', keywords: ['inscription', 'nouvelle agence', 'essai'], visible: platform },
      { id: 'zones', label: 'Zones de la bourse', route: '/plateforme/zones', icon: 'map', hint: 'Villes ouvertes à la bourse aux mandats', keywords: ['villes'], visible: platform },
      { id: 'usage-agences', label: 'Usage des agences', route: '/plateforme/usage-agences', icon: 'trending-up', hint: 'Activité de chaque agence sur 30 jours et avis reçus', keywords: ['avis', 'adoption', 'activité'], visible: platform },
      { id: 'abonnements', label: 'Abonnements', route: '/plateforme/abonnements', icon: 'coin', hint: 'Abonnements des agences et virements à rapprocher', keywords: ['factures', 'virements', 'paiements'], visible: platform },
      { id: 'parrainages', label: 'Parrainages', route: '/plateforme/parrainages', icon: 'megaphone', hint: 'Parrainages à valider, partenaires, mois offerts et primes à verser', keywords: ['parrainage', 'affiliation', 'partenaires', 'primes'], visible: (c) => c.superAdmin && !!c.referral },
      { id: 'integrations-plateforme', label: 'Applications reliées', route: '/plateforme/integrations', icon: 'globe', hint: 'Suspendre une application, la réserver aux testeurs, journal des connexions', keywords: ['intégrations', 'google', 'microsoft', 'testeurs', 'oauth'], visible: platform },
      { id: 'reglages', label: 'Réglages du serveur', route: '/plateforme/reglages', icon: 'sliders', hint: 'Réglages remplis ou manquants : paiement, agendas, signature', keywords: ['configuration', 'stripe', 'rib'], visible: platform },
      { id: 'mcp-ia', label: 'MCP et IA', route: '/plateforme/mcp', icon: 'code', hint: 'Consulter la console depuis Claude ou ChatGPT, et fournisseur d’IA par défaut', keywords: ['fournisseur', 'llm', 'claude', 'chatgpt', 'openai', 'clé'], visible: (c) => c.superAdmin || !!c.moderator },
      { id: 'assistant-portail', label: 'Assistant du portail', route: '/plateforme/assistant-portail', icon: 'sparkle', hint: 'Allumer ou éteindre l’assistant du portail commun, plafond du jour et budget du mois', keywords: ['agent ia', 'chat', 'fenêtre', 'plafond', 'budget', 'portail commun'], visible: platform },
      { id: 'journal', label: 'Journal de la plateforme', route: '/plateforme/journal', icon: 'clock', hint: 'Actions de l’équipe Atlas : qui, quand et pourquoi', keywords: ['audit', 'historique', 'traçabilité'], visible: platform },
    ],
  },
  {
    id: 'commercial',
    label: 'Commercial Atlas',
    items: [
      { id: 'demos', label: 'Demandes de démo', route: '/pro/b2b-demo', icon: 'building', hint: 'Demandes de démo reçues par la vitrine, jusqu’à la signature', keywords: ['b2b', 'démo', 'vitrine'], visible: (c) => c.hasB2bDemos },
    ],
  },
  {
    id: 'compte',
    label: null,
    items: [
      { id: 'parametres', label: 'Paramètres', route: '/pro/parametres', icon: 'settings', hint: 'Votre profil, l’agence, l’équipe, l’abonnement et les intégrations', keywords: ['profil', 'équipe', 'compte', 'settings'], accountant: true },
    ],
  },
];

/** Groupes visibles, sans les groupes vides. */
export function visibleGroups(groups: NavGroup[], c: NavContext): NavGroup[] {
  // Un modérateur sans rôle d'agence n'a que la plateforme : le reste lui serait refusé.
  const shown = c.moderator && !c.agencyMember ? groups.filter((g) => g.id === 'plateforme') : groups;
  // Un comptable seul n'a que son compte et la comptabilité (SF-25).
  const allowed = (i: NavItem) => (c.accountant ? !!i.accountant : !i.visible || i.visible(c));
  return shown
    .map((g) => ({ ...g, items: g.items.filter(allowed) }))
    .filter((g) => g.items.length > 0);
}

/** Entrées visibles du menu, pour la barre latérale, le tiroir et la palette de commandes. */
@Injectable({ providedIn: 'root' })
export class NavigationService {
  private readonly auth = inject(AuthService);
  private readonly features = inject(FeatureService);
  private readonly http = inject(HttpClient);
  private readonly referral = inject(REFERRAL_ENABLED);

  readonly hasCoop = signal(false);
  readonly hasB2bDemos = signal(false);
  readonly agencyVerified = signal(false);
  /** Nouveaux clients, tâches du jour, relances et visites à planifier (vos dossiers). */
  readonly relancesCount = signal(0);
  /** Demandes de passage que les agents ont faites et qui attendent un manager. */
  readonly validationsCount = signal(0);

  readonly context = computed<NavContext>(() => {
    const superAdmin = this.auth.hasRole('SUPER_ADMIN');
    const isAdmin = this.auth.hasRole('ADMIN') || superAdmin;
    const isManager = isAdmin || this.auth.hasRole('MANAGER');
    const agent = this.auth.hasRole('AGENT') || this.auth.hasRole('PRO');
    return {
      agencyMember: isManager || agent,
      manager: isManager,
      admin: isAdmin,
      superAdmin,
      moderator: this.auth.hasRole('MODERATOR'),
      accountant: !isManager && !agent && !superAdmin && this.auth.hasRole('ACCOUNTANT'),
      hasCoop: this.hasCoop(),
      agencyVerified: this.agencyVerified(),
      hasB2bDemos: this.hasB2bDemos(),
      referral: this.referral,
      feature: (key) => this.features.isEnabled(key),
    };
  });

  readonly groups = computed(() => visibleGroups(NAV_GROUPS, this.context()));
  readonly items = computed(() => this.groups().flatMap((g) => g.items));

  loadValidationsCount(): void {
    if (!this.context().manager) return;
    this.http
      .get<unknown[]>('/api/v1/status-change-requests', {
        params: new HttpParams().set('status', 'PENDING'),
        context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
      })
      .subscribe({
        next: (r) => this.validationsCount.set(r.length),
        error: () => this.validationsCount.set(0),
      });
  }

  /** Badge des relances : tout ce qui demande une action de l'agent aujourd'hui. */
  loadRelancesCount(): void {
    if (!this.context().agencyMember) return;
    this.http
      .get<BuyerInboxResponse>('/api/v1/buyer-inbox', {
        params: new HttpParams().set('mine', true),
        context: new HttpContext().set(SILENT_HTTP_ERRORS, true),
      })
      .subscribe({
        next: (r) => this.relancesCount.set(waitingCount(r.counts)),
        error: () => this.relancesCount.set(0),
      });
  }
}
