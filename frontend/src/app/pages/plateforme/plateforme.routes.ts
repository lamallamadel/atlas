import { Routes } from '@angular/router';
import { RoleGuard } from '../../guards/role.guard';
import { referralPagesOn } from '../vitrine/shared/vitrine-referral';

/**
 * Console de la plateforme (SF-26) : écrans de l'équipe Atlas, hors de l'espace Pro des agences.
 * Le modérateur n'ouvre que la file « À traiter », la modération et les signalements ; le serveur refuse de toute façon le reste.
 */
export const PLATEFORME_ROUTES: Routes = [
  { path: '', redirectTo: 'a-traiter', pathMatch: 'full' },
  {
    path: 'a-traiter',
    loadComponent: () => import('./accueil.component').then(m => m.AccueilComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformHomePage', roles: ['SUPER_ADMIN', 'MODERATOR'] }
  },
  {
    path: 'reglages',
    loadComponent: () => import('./reglages.component').then(m => m.ReglagesComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformSettingsPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'mcp',
    loadComponent: () => import('./llm-platform.component').then(m => m.LlmPlatformComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformMcpPage', roles: ['SUPER_ADMIN', 'MODERATOR'] }
  },
  {
    // Assistant du portail commun (SF-33, EX-AGT-110) : interrupteur, plafond du jour, budget du mois.
    path: 'assistant-portail',
    loadComponent: () => import('./assistant-portail.component').then(m => m.AssistantPortailComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformPortalAssistantPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'moderation',
    loadComponent: () => import('../moderation/owner-moderation.component').then(m => m.OwnerModerationComponent),
    canActivate: [RoleGuard],
    data: { animation: 'ModerationPage', roles: ['SUPER_ADMIN', 'MODERATOR'] }
  },
  {
    path: 'signalements',
    loadComponent: () => import('./signalements.component').then(m => m.SignalementsComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformReportsPage', roles: ['SUPER_ADMIN', 'MODERATOR'] }
  },
  {
    path: 'organisations',
    loadComponent: () => import('./organisations.component').then(m => m.OrganisationsComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformOrganizationsPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'organisations/:orgId',
    loadComponent: () => import('./agence.component').then(m => m.AgenceComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformAgencyPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'agences/nouvelle',
    loadComponent: () => import('./agence-nouvelle.component').then(m => m.AgenceNouvelleComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformNewAgencyPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'demandes',
    loadComponent: () => import('./demandes.component').then(m => m.DemandesComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformRequestsPage', roles: ['SUPER_ADMIN'] }
  },
  {
    // Applications reliées par les membres (SF-15) : suspension, accès anticipé, testeurs, journal.
    path: 'integrations',
    loadComponent: () => import('./integrations.component').then(m => m.IntegrationsPlateformeComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformIntegrationsPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'journal',
    loadComponent: () => import('./journal.component').then(m => m.JournalComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformJournalPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'zones',
    loadComponent: () => import('../zones/marketplace-zones.component').then(m => m.MarketplaceZonesComponent),
    canActivate: [RoleGuard],
    data: { animation: 'ZonesPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'usage-agences',
    loadComponent: () => import('../platform-adoption/platform-adoption.component').then(m => m.PlatformAdoptionComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformAdoptionPage', roles: ['SUPER_ADMIN'] }
  },
  {
    path: 'abonnements',
    loadComponent: () => import('../billing/platform-billing.component').then(m => m.PlatformBillingComponent),
    canActivate: [RoleGuard],
    data: { animation: 'PlatformBillingPage', roles: ['SUPER_ADMIN'] }
  },
  {
    // Parrainage (SF-14) : suivi par l'équipe Atlas ; le serveur répond 404 tant que le module est éteint.
    path: 'parrainages',
    loadComponent: () => import('../referral/referral-admin.component').then(m => m.ReferralAdminComponent),
    canMatch: [referralPagesOn],
    canActivate: [RoleGuard],
    data: { animation: 'ReferralAdminPage', roles: ['SUPER_ADMIN'] }
  },
];
