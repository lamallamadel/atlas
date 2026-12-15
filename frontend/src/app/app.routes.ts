import { Routes } from '@angular/router';
import { AppLayoutComponent } from './layout/app-layout/app-layout.component';
import { PublicLayoutComponent } from './layout/public-layout/public-layout.component';
import { LoginComponent } from './pages/login/login.component';
import { AccessDeniedComponent } from './pages/access-denied/access-denied.component';
import { SessionExpiredComponent } from './pages/session-expired/session-expired.component';
import { ReportsDashboardComponent } from './components/reports-dashboard.component';
import { ObservabilityDashboardComponent } from './components/observability-dashboard.component';
import { SearchComponent } from './pages/search/search.component';
import { TaskListComponent } from './components/task-list.component';
import { CalendarViewComponent } from './components/calendar-view.component';
import { SettingsPageComponent } from './components/settings-page.component';
import { AuthGuard } from './guards/auth.guard';
import { RoleGuard } from './guards/role.guard';
import { captureReferral, referralPagesOn } from './pages/vitrine/shared/vitrine-referral';

export const routes: Routes = [
  // ── Standalone pages ──────────────────────────────────────────
  { path: 'login',          component: LoginComponent,          data: { animation: 'LoginPage' } },
  { path: 'auth/callback',  component: LoginComponent,          data: { animation: 'LoginPage' } },
  { path: 'signup',         loadComponent: () => import('./pages/signup/signup.component').then(m => m.SignupComponent), data: { animation: 'SignupPage' } },
  { path: 'access-denied',  component: AccessDeniedComponent,  data: { animation: 'AccessDeniedPage' } },
  { path: 'session-expired',component: SessionExpiredComponent, data: { animation: 'SessionExpiredPage' } },

  // ── PUBLIC LAYOUT — Portail B2C + Vitrine B2B ─────────────────
  {
    path: '',
    component: PublicLayoutComponent,
    children: [
      // Portail B2C (lazy-loaded)
      // Liens courts des alertes WhatsApp du propriétaire (/p/c12, /p/d5)
      {
        path: 'p/:ref',
        canActivate: [AuthGuard, RoleGuard],
        data: { roles: ['OWNER'] },
        loadComponent: () => import('./pages/owner/owner-link.component').then(m => m.OwnerLinkComponent)
      },
      {
        path: '',
        loadChildren: () => import('./pages/portail/portail.routes').then(m => m.PORTAIL_ROUTES)
      },
      // Cas d'usage n°1 — espace propriétaire (inscription publique, le reste réservé au rôle OWNER)
      {
        path: 'proprietaire/inscription',
        loadComponent: () => import('./pages/owner/owner-signup.component').then(m => m.OwnerSignupComponent)
      },
      {
        path: 'proprietaire',
        canActivate: [AuthGuard, RoleGuard],
        data: { roles: ['OWNER'] },
        children: [
          { path: '', loadComponent: () => import('./pages/owner/owner-home.component').then(m => m.OwnerHomeComponent) },
          { path: 'biens/:id', loadComponent: () => import('./pages/owner/owner-property.component').then(m => m.OwnerPropertyComponent) },
          { path: 'contacts/:id', loadComponent: () => import('./pages/owner/owner-lead.component').then(m => m.OwnerLeadComponent) },
          { path: 'demandes/:id', loadComponent: () => import('./pages/owner/owner-request.component').then(m => m.OwnerRequestComponent) },
          { path: 'mandats/:id', loadComponent: () => import('./pages/owner/owner-mandate.component').then(m => m.OwnerMandateComponent) },
        ]
      },
      // Vitrine B2B (lazy-loaded)
      {
        path: 'biz',
        // Lien de parrainage /biz?ref=CODE : gardé 90 jours, seulement quand le module est allumé.
        canActivateChild: [captureReferral],
        loadChildren: () => import('./pages/vitrine/vitrine.routes').then(m => m.VITRINE_ROUTES)
      },
    ]
  },

  // ── ESPACE PRO — authenticated layout ─────────────────────────
  {
    path: 'pro',
    component: AppLayoutComponent,
    canActivate: [AuthGuard],
    children: [
      { path: '', redirectTo: 'dashboard', pathMatch: 'full' },
      {
        path: 'dashboard',
        loadComponent: () => import('./pages/dashboard/dashboard.component').then(m => m.DashboardComponent),
        data: { animation: 'DashboardPage' }
      },
      // Bienvenue de l'essai : liste de démarrage et ressources (ouverte depuis la carte de l'accueil).
      {
        path: 'bienvenue',
        loadComponent: () => import('./pages/bienvenue/bienvenue.component').then(m => m.BienvenueComponent),
        data: { animation: 'BienvenuePage' }
      },
      // Rapports : indicateurs de l'agence, pour les managers et l'administrateur (menu « Pilotage »).
      { path: 'reports',       component: ReportsDashboardComponent, canActivate: [RoleGuard], data: { animation: 'ReportsPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] } },
      // Suivi des envois : files, délais, échecs et quotas des fournisseurs, réservé aux administrateurs.
      { path: 'observability', component: ObservabilityDashboardComponent, canActivate: [RoleGuard], data: { animation: 'ObservabilityPage', roles: ['ADMIN', 'SUPER_ADMIN'] } },
      { path: 'search',        component: SearchComponent,               data: { animation: 'SearchPage' } },
      { path: 'tasks',         component: TaskListComponent,             data: { animation: 'TasksPage' } },
      { path: 'calendar',      component: CalendarViewComponent,         data: { animation: 'CalendarPage' } },
      // Passages de statut à valider (managers et administrateur).
      {
        path: 'validations',
        loadComponent: () => import('./pages/validations/validations.component').then(m => m.ValidationsComponent),
        canActivate: [RoleGuard],
        data: { animation: 'ValidationsPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] }
      },
      {
        path: 'relances',
        loadComponent: () => import('./pages/relances/relances.component').then(m => m.RelancesComponent),
        data: { animation: 'RelancesPage' }
      },
      // Paramètres : une route par rubrique (compte pour tous, agence pour l'administrateur et les managers)
      {
        path: 'parametres',
        loadComponent: () => import('./pages/settings/settings-shell.component').then(m => m.SettingsShellComponent),
        data: { animation: 'SettingsPage' },
        children: [
          { path: '', redirectTo: 'profil', pathMatch: 'full' },
          {
            path: 'profil',
            loadComponent: () => import('./pages/settings/profile-settings.component').then(m => m.ProfileSettingsComponent),
            data: { title: 'Profil', description: 'Votre identité dans l’agence et vos coordonnées de connexion.' }
          },
          {
            path: 'preferences',
            component: SettingsPageComponent,
            data: {
              title: 'Préférences',
              description: 'Langue, affichage, thème, formats régionaux et raccourcis clavier.',
              sections: ['preferences', 'appearance', 'shortcuts']
            }
          },
          {
            path: 'notifications',
            component: SettingsPageComponent,
            data: { title: 'Notifications', description: 'Où et pour quels événements vous êtes prévenu.', sections: ['notifications'] }
          },
          {
            path: 'agenda',
            loadComponent: () => import('./pages/settings/agenda-settings.component').then(m => m.AgendaSettingsComponent),
            data: { title: 'Agenda', description: 'Votre Google Agenda ou votre Outlook, synchronisé avec vos rendez-vous Atlas.' }
          },
          {
            path: 'securite',
            loadComponent: () => import('./pages/settings/security-settings.component').then(m => m.SecuritySettingsComponent),
            data: { title: 'Sécurité', description: 'Mot de passe, double authentification et session.' }
          },
          {
            path: 'agence',
            loadComponent: () => import('./pages/settings/agency-info-settings.component').then(m => m.AgencyInfoSettingsComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'],
              title: 'Informations',
              description: 'Identité de l’agence, vérification et profil public de la bourse aux mandats.'
            }
          },
          {
            path: 'abonnement',
            loadComponent: () => import('./pages/settings/subscription-settings.component').then(m => m.SubscriptionSettingsComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'MANAGER'],
              title: 'Abonnement',
              description: 'Votre offre, son paiement par carte ou par virement, et vos factures. L’administrateur choisit l’offre.'
            }
          },
          {
            // Parrainage (SF-14) : rubrique montrée seulement si environment.referral est allumé.
            path: 'parrainage',
            loadComponent: () => import('./pages/settings/referral-settings.component').then(m => m.ReferralSettingsComponent),
            // Module éteint : la route n'existe pas (page introuvable), au lieu d'un écran en erreur.
            canMatch: [referralPagesOn],
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'MANAGER'],
              title: 'Parrainage',
              description: 'Votre code, ce qu’il vous rapporte et les agences que vous avez recommandées. L’administrateur peut changer de code.'
            }
          },
          {
            path: 'equipe',
            loadComponent: () => import('./pages/team/team.component').then(m => m.TeamComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'],
              embedded: true,
              title: 'Équipe',
              description: 'Membres de l’agence, rôles, accès aux dossiers, distribution des leads et visites en ligne.'
            }
          },
          {
            path: 'export',
            loadComponent: () => import('./pages/settings/export-donnees-settings.component').then(m => m.ExportDonneesSettingsComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'SUPER_ADMIN'],
              title: 'Export des données',
              description: 'Toutes les données de l’agence dans un fichier, pour les garder ou les reprendre ailleurs. Réservé à l’administrateur.'
            }
          },
          {
            path: 'integrations/whatsapp',
            loadComponent: () => import('./pages/settings/whatsapp-config.component').then(m => m.WhatsAppConfigComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'SUPER_ADMIN'],
              title: 'WhatsApp Business',
              description: 'Relier le compte WhatsApp Business de l’agence (Meta). Réservé à l’administrateur : les clés donnent le droit d’écrire à vos clients au nom de l’agence.'
            }
          },          {
            path: 'api',
            loadComponent: () => import('./pages/settings/acces-api-settings.component').then(m => m.ApiAccessSettingsComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'SUPER_ADMIN'],
              title: 'Accès API',
              description: 'Clés d’API et webhooks pour relier vos outils à Atlas. Une clé ouvre les données de l’agence : réservé à l’administrateur.'
            }
          },
          {
            path: 'integrations',
            loadComponent: () => import('./pages/settings/integrations-settings.component').then(m => m.IntegrationsSettingsComponent),
            data: {
              title: 'Intégrations',
              description: 'Votre agenda, la diffusion des annonces sur Mubawab et Avito et, pour l’agence, WhatsApp Business. Un état n’est affiché que s’il est vérifié.'
            }
          },
        ]
      },
      { path: 'settings', redirectTo: 'parametres/preferences', pathMatch: 'full' },
      {
        path: 'programmes',
        loadComponent: () => import('./pages/programmes/programmes.component').then(m => m.ProgrammesComponent),
        data: { animation: 'ProgrammesPage' }
      },
      {
        path: 'programmes/:id',
        loadComponent: () => import('./pages/programmes/programme-detail.component').then(m => m.ProgrammeDetailComponent),
        data: { animation: 'ProgrammePage' }
      },
      {
        path: 'coop',
        loadComponent: () => import('./pages/coop/coop-groups.component').then(m => m.CoopGroupsComponent),
        data: { animation: 'CoopPage' }
      },
      {
        path: 'coop/:id',
        loadComponent: () => import('./pages/coop/coop-group-detail.component').then(m => m.CoopGroupDetailComponent),
        data: { animation: 'CoopGroupPage' }
      },
      {
        path: 'b2b-demo',
        loadComponent: () => import('./pages/b2b-demo/b2b-demo.component').then(m => m.B2bDemoComponent),
        data: { animation: 'B2bDemoPage' }
      },
      { path: 'team', redirectTo: 'parametres/equipe', pathMatch: 'full' },
      // Cas d'usage n°1, lot B — bourse aux mandats, côté agence
      {
        path: 'mandats',
        loadComponent: () => import('./pages/marketplace/marketplace.component').then(m => m.MarketplaceComponent),
        data: { animation: 'MarketplacePage' }
      },
      {
        path: 'mandats/profil',
        loadComponent: () => import('./pages/marketplace/agency-marketplace-profile.component').then(m => m.AgencyMarketplaceProfileComponent),
        data: { animation: 'MarketplaceProfilePage' }
      },
      {
        path: 'mandats/demandes/:id',
        loadComponent: () => import('./pages/marketplace/marketplace-request.component').then(m => m.MarketplaceRequestComponent),
        data: { animation: 'MarketplaceRequestPage' }
      },
      {
        path: 'mandats/propositions/:proposalId',
        loadComponent: () => import('./pages/marketplace/marketplace-request.component').then(m => m.MarketplaceRequestComponent),
        data: { animation: 'MarketplaceProposalPage' }
      },
      // Pilotage — pourquoi l'agence gagne ou perd ses dossiers (phase 1, lecture seule)
      {
        path: 'gagnes-perdus',
        loadComponent: () => import('./pages/win-loss/win-loss.component').then(m => m.WinLossComponent),
        canActivate: [RoleGuard],
        data: { animation: 'WinLossPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] }
      },
      // Pilotage — parcours des dossiers arrivés, étape par étape (phase 6)
      {
        path: 'parcours',
        loadComponent: () => import('./pages/journey/journey.component').then(m => m.JourneyComponent),
        canActivate: [RoleGuard],
        data: { animation: 'JourneyPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] }
      },
      {
        path: 'zones',
        loadComponent: () => import('./pages/zones/marketplace-zones.component').then(m => m.MarketplaceZonesComponent),
        canActivate: [RoleGuard],
        data: { animation: 'ZonesPage', roles: ['SUPER_ADMIN'] }
      },
      {
        path: 'usage-agences',
        loadComponent: () => import('./pages/platform-adoption/platform-adoption.component').then(m => m.PlatformAdoptionComponent),
        canActivate: [RoleGuard],
        data: { animation: 'PlatformAdoptionPage', roles: ['SUPER_ADMIN'] }
      },
      {
        path: 'abonnements',
        loadComponent: () => import('./pages/billing/platform-billing.component').then(m => m.PlatformBillingComponent),
        canActivate: [RoleGuard],
        data: { animation: 'PlatformBillingPage', roles: ['SUPER_ADMIN'] }
      },
      {
        // Parrainage (SF-14) : suivi par l'équipe Atlas ; le serveur répond 404 tant que le module est éteint.
        path: 'parrainages',
        loadComponent: () => import('./pages/referral/referral-admin.component').then(m => m.ReferralAdminComponent),
        canMatch: [referralPagesOn],
        canActivate: [RoleGuard],
        data: { animation: 'ReferralAdminPage', roles: ['SUPER_ADMIN'] }
      },
      {
        path: 'moderation',
        loadComponent: () => import('./pages/moderation/owner-moderation.component').then(m => m.OwnerModerationComponent),
        canActivate: [RoleGuard],
        data: { animation: 'ModerationPage', roles: ['SUPER_ADMIN'] }
      },
      {
        path: 'annonces',
        loadChildren: () => import('./pages/annonces/annonces.routes').then(m => m.ANNONCES_ROUTES),
        data: { animation: 'AnnoncesPage' }
      },
      {
        path: 'dossiers',
        loadChildren: () => import('./pages/dossiers/dossiers.routes').then(m => m.DOSSIERS_ROUTES),
        data: { animation: 'DossiersPage' }
      },
      {
        path: 'workflow-admin',
        loadChildren: () => import('./pages/workflow-admin/workflow-admin.routes').then(m => m.WORKFLOW_ADMIN_ROUTES),
        // Règles et modèles : configuration des étapes et automatisations, administrateurs seulement.
        canActivate: [RoleGuard],
        data: { animation: 'WorkflowAdminPage', roles: ['ADMIN', 'SUPER_ADMIN'] }
      }
    ]
  },

  // Legacy root redirect — forward old /dashboard, /dossiers etc. to /pro/*
  { path: 'dashboard',       redirectTo: 'pro/dashboard', pathMatch: 'full' },
  { path: 'dossiers',        redirectTo: 'pro/dossiers',  pathMatch: 'prefix' },
  { path: 'annonces',        redirectTo: 'pro/annonces',  pathMatch: 'prefix' },
  { path: 'calendar',        redirectTo: 'pro/calendar',  pathMatch: 'full' },
  { path: 'relances',        redirectTo: 'pro/relances',  pathMatch: 'full' },
  { path: 'tasks',           redirectTo: 'pro/tasks',     pathMatch: 'full' },
  { path: 'settings',        redirectTo: 'pro/parametres/preferences', pathMatch: 'full' },
  { path: 'parametres',      redirectTo: 'pro/parametres', pathMatch: 'full' },
  { path: 'team',            redirectTo: 'pro/parametres/equipe', pathMatch: 'full' },
  { path: 'b2b-demo',        redirectTo: 'pro/b2b-demo',  pathMatch: 'full' },
  { path: 'coop',            redirectTo: 'pro/coop',      pathMatch: 'full' },
  { path: 'mandats',         redirectTo: 'pro/mandats',   pathMatch: 'full' },
  { path: 'reports',         redirectTo: 'pro/reports',   pathMatch: 'full' },
  { path: 'observability',   redirectTo: 'pro/observability', pathMatch: 'full' },
  { path: 'search',          redirectTo: 'pro/search',    pathMatch: 'full' },
  { path: 'workflow-admin',  redirectTo: 'pro/workflow-admin', pathMatch: 'prefix' },
  // Ancien bouton « Plus » de la barre mobile (il ouvre désormais le menu).
  { path: 'menu',            redirectTo: 'pro/dashboard', pathMatch: 'full' },

  // Anciennes adresses du portail client : l'espace client s'ouvre désormais par /espace-client/<lien>.
  { path: 'customer-portal', redirectTo: '', pathMatch: 'prefix' },

  { path: '**', redirectTo: '' }
];
