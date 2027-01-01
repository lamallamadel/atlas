import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import { PublicLayoutComponent } from './layout/public-layout/public-layout.component';
import { AuthGuard } from './guards/auth.guard';
import { onboardingGuard } from './guards/onboarding.guard';
import { RoleGuard } from './guards/role.guard';
import { captureReferral, referralPagesOn } from './pages/vitrine/shared/vitrine-referral';

// Chaque écran se charge à la demande : un visiteur du portail ne télécharge ni l'agenda ni les rapports.
export const routes: Routes = [
  // ── Standalone pages ──────────────────────────────────────────
  { path: 'login',          loadComponent: () => import('./pages/login/login.component').then(m => m.LoginComponent),          data: { animation: 'LoginPage' } },
  { path: 'auth/callback',  loadComponent: () => import('./pages/auth-callback/auth-callback.component').then(m => m.AuthCallbackComponent), data: { animation: 'LoginPage' } },
  { path: 'signup',         loadComponent: () => import('./pages/signup/signup.component').then(m => m.SignupComponent), data: { animation: 'SignupPage' } },
  { path: 'access-denied',  loadComponent: () => import('./pages/access-denied/access-denied.component').then(m => m.AccessDeniedComponent),  data: { animation: 'AccessDeniedPage' } },
  { path: 'session-expired',loadComponent: () => import('./pages/session-expired/session-expired.component').then(m => m.SessionExpiredComponent), data: { animation: 'SessionExpiredPage' } },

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
      // Mot de passe oublié d'un propriétaire : code par SMS (son identifiant est son téléphone).
      {
        path: 'proprietaire/mot-de-passe',
        loadComponent: () => import('./pages/owner/owner-password-reset.component').then(m => m.OwnerPasswordResetComponent)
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

  // ── CONSOLE PLATEFORME — équipe Atlas (SF-26) ─────────────────
  {
    path: 'plateforme',
    loadComponent: () => import('./layout/app-layout/app-layout.component').then(m => m.AppLayoutComponent),
    canActivate: [AuthGuard, RoleGuard],
    data: { roles: ['SUPER_ADMIN', 'MODERATOR'] },
    loadChildren: () => import('./pages/plateforme/plateforme.routes').then(m => m.PLATEFORME_ROUTES)
  },

  // Salle de visio (SF-32) : plein écran, sans menu. L'entrée est sur la page de la réunion.
  { path: 'pro/reunions/:id/salle', canActivate: [AuthGuard], loadComponent: () => import('./pages/reunions/meeting-room.component').then(m => m.MeetingRoomComponent), data: { animation: 'SallePage' } },

  // ── ESPACE PRO — authenticated layout ─────────────────────────
  {
    path: 'pro',
    loadComponent: () => import('./layout/app-layout/app-layout.component').then(m => m.AppLayoutComponent),
    canActivate: [AuthGuard],
    // Mise en route : une étape bloquante (coordonnées de l'agence, téléphone) passe avant le reste.
    canActivateChild: [AuthGuard, onboardingGuard],
    children: [
      { path: '', redirectTo: 'dashboard', pathMatch: 'full' },
      {
        path: 'dashboard',
        loadComponent: () => import('./pages/dashboard/dashboard.component').then(m => m.DashboardComponent),
        data: { animation: 'DashboardPage' }
      },
      {
        path: 'mise-en-route',
        loadComponent: () => import('./pages/mise-en-route/mise-en-route.component').then(m => m.MiseEnRouteComponent),
        data: { animation: 'MiseEnRoutePage' }
      },
      // Bienvenue de l'essai : liste de démarrage et ressources (ouverte depuis la carte de l'accueil).
      {
        path: 'bienvenue',
        loadComponent: () => import('./pages/bienvenue/bienvenue.component').then(m => m.BienvenueComponent),
        data: { animation: 'BienvenuePage' }
      },
      // Rapports : indicateurs de l'agence, pour les managers et l'administrateur (menu « Pilotage »).
      { path: 'reports',       loadComponent: () => import('./components/reports-dashboard.component').then(m => m.ReportsDashboardComponent), canActivate: [RoleGuard], data: { animation: 'ReportsPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] } },
      // Suivi des envois : files, délais, échecs et quotas des fournisseurs, réservé aux administrateurs.
      { path: 'observability', loadComponent: () => import('./components/observability-dashboard.component').then(m => m.ObservabilityDashboardComponent), canActivate: [RoleGuard], data: { animation: 'ObservabilityPage', roles: ['ADMIN', 'SUPER_ADMIN'] } },
      { path: 'search',        loadComponent: () => import('./pages/search/search.component').then(m => m.SearchComponent),               data: { animation: 'SearchPage' } },
      // Atlas IA : accueil et compétences (étape 3).
      { path: 'assistant',              loadComponent: () => import('./pages/assistant/assistant-home.component').then(m => m.AssistantHomeComponent), data: { animation: 'AssistantPage' } },
      { path: 'assistant/programmees',  loadComponent: () => import('./pages/assistant/assistant-schedules.component').then(m => m.AssistantSchedulesComponent), data: { animation: 'AssistantSchedulesPage' } },
      { path: 'assistant/competences',  loadComponent: () => import('./pages/assistant/assistant-skills.component').then(m => m.AssistantSkillsComponent), data: { animation: 'AssistantSkillsPage' } },
      { path: 'tasks',         loadComponent: () => import('./components/task-list.component').then(m => m.TaskListComponent),             data: { animation: 'TasksPage' } },
      { path: 'calendar',      loadComponent: () => import('./components/calendar-view.component').then(m => m.CalendarViewComponent),         data: { animation: 'CalendarPage' } },
      // Agents IA de l'agence (SF-33) : l'administrateur allume et éteint, le manager et l'accès support lisent.
      { path: 'agents-ia',     loadComponent: () => import('./pages/agents-ia/agents-ia.component').then(m => m.AgentsIaComponent), canActivate: [RoleGuard], data: { animation: 'AgentsIaPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] } },
      // Page d'un agent IA : réglages, essai (administrateur et manager) et historique.
      { path: 'agents-ia/:key', loadComponent: () => import('./pages/agents-ia/agent-settings.component').then(m => m.AgentSettingsComponent), canActivate: [RoleGuard], data: { animation: 'AgentIaPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] } },
      // Réunions d'équipe et absences (SF-32), module `module.meeting`.
      { path: 'reunions',      loadComponent: () => import('./pages/reunions/reunions.component').then(m => m.ReunionsComponent), data: { animation: 'ReunionsPage' } },
      { path: 'reunions/:id/compte-rendu', loadComponent: () => import('./pages/reunions/meeting-report.component').then(m => m.MeetingReportComponent), data: { animation: 'CompteRenduPage' } },
      { path: 'reunions/:id',  loadComponent: () => import('./pages/reunions/reunion.component').then(m => m.ReunionComponent), data: { animation: 'ReunionPage' } },
      // Facturation des honoraires et logiciel comptable (SF-25) : administrateur et comptable.
      {
        path: 'comptabilite',
        loadComponent: () => import('./pages/comptabilite/comptabilite.component').then(m => m.ComptabiliteComponent),
        canActivate: [RoleGuard],
        data: { animation: 'ComptabilitePage', roles: ['ADMIN', 'ACCOUNTANT'] }
      },
      // Contacts, clients et comptes (ADR 0015).
      { path: 'contacts',      loadComponent: () => import('./pages/contacts/contacts.component').then(m => m.ContactsComponent), data: { animation: 'ContactsPage' } },
      // Import des contacts Google et Outlook (SF-18), avant « contacts/:id ».
      { path: 'contacts/import', loadComponent: () => import('./pages/contacts/contacts-app-import.component').then(m => m.ContactsAppImportComponent), data: { animation: 'ContactsImportPage' } },
      { path: 'contacts/:id',  loadComponent: () => import('./pages/contacts/contact-detail.component').then(m => m.ContactDetailComponent), data: { animation: 'ContactPage' } },
      { path: 'societes/:id',  loadComponent: () => import('./pages/contacts/company-detail.component').then(m => m.CompanyDetailComponent), data: { animation: 'CompanyPage' } },
      { path: 'clients',       loadComponent: () => import('./pages/clients/clients.component').then(m => m.ClientsComponent), data: { animation: 'ClientsPage' } },
      { path: 'campagnes',     loadComponent: () => import('./pages/campaigns/campaigns.component').then(m => m.CampaignsComponent), data: { animation: 'CampaignsPage' } },
      { path: 'campagnes/canaux', loadComponent: () => import('./pages/campaigns/campaign-channels.component').then(m => m.CampaignChannelsComponent), data: { animation: 'CampaignChannelsPage' } },
      { path: 'campagnes/nouvelle', loadComponent: () => import('./pages/campaigns/campaign-create.component').then(m => m.CampaignCreateComponent), data: { animation: 'CampaignCreatePage' } },
      { path: 'campagnes/:id', loadComponent: () => import('./pages/campaigns/campaign-detail.component').then(m => m.CampaignDetailComponent), data: { animation: 'CampaignPage' } },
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
            loadComponent: () => import('./components/settings-page.component').then(m => m.SettingsPageComponent),
            data: {
              title: 'Préférences',
              description: 'Langue, affichage, thème, formats régionaux et raccourcis clavier.',
              sections: ['preferences', 'appearance', 'shortcuts']
            }
          },
          {
            path: 'notifications',
            loadComponent: () => import('./components/settings-page.component').then(m => m.SettingsPageComponent),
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
            path: 'mcp',
            loadComponent: () => import('./pages/settings/mcp-settings.component').then(m => m.McpSettingsComponent),
            data: {
              title: 'MCP et IA',
              description: 'Atlas depuis Claude ou ChatGPT, et le service d’IA qui répond dans Atlas.'
            }
          },
          {
            path: 'applications-autorisees',
            loadComponent: () => import('./pages/settings/authorized-apps-settings.component').then(m => m.AuthorizedAppsSettingsComponent),
            data: { title: 'Applications autorisées', description: 'Les outils que vous avez autorisés à agir en votre nom, et le retrait de leur accès.' }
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
            path: 'modeles-whatsapp',
            loadComponent: () => import('./pages/settings/whatsapp-templates-settings.component').then(m => m.WhatsappTemplatesSettingsComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'MANAGER'],
              title: 'Modèles WhatsApp',
              description: 'Les messages que l’agence peut envoyer sans attendre que le client écrive. Meta les relit une fois ; vos agents les choisissent ensuite depuis le dossier.'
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
            path: 'applications',
            loadComponent: () => import('./pages/settings/applications-settings.component').then(m => m.ApplicationsSettingsComponent),
            canActivate: [RoleGuard],
            data: {
              roles: ['ADMIN', 'SUPER_ADMIN'],
              title: 'Applications',
              description: 'Les applications privées de l’agence : elles agissent au nom d’un membre qui les autorise, ou pour l’agence entière. Réservé à l’administrateur.'
            }
          },
          {
            path: 'integrations',
            loadComponent: () => import('./pages/settings/integrations-settings.component').then(m => m.IntegrationsSettingsComponent),
            data: {
              title: 'Intégrations',
              description: 'Les applications que vous reliez à Atlas (agenda…), la diffusion des annonces sur Mubawab et Avito et, pour l’agence, WhatsApp Business. Un état n’est affiché que s’il est vérifié.'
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
      // Adresses des alertes déjà envoyées : elles ouvrent la bourse sur la bonne ligne.
      { path: 'mandats/demandes/:id', redirectTo: r => inject(Router).createUrlTree(['/pro/mandats'], { queryParams: { demande: r.params['id'] } }) },
      { path: 'mandats/propositions/:proposalId', redirectTo: r => inject(Router).createUrlTree(['/pro/mandats'], { queryParams: { proposition: r.params['proposalId'] } }) },
      // Pilotage — pourquoi l'agence gagne ou perd ses dossiers (phase 1, lecture seule)
      {
        path: 'gagnes-perdus',
        loadComponent: () => import('./pages/win-loss/win-loss.component').then(m => m.WinLossComponent),
        canActivate: [RoleGuard],
        data: { animation: 'WinLossPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] }
      },
      // Pilotage — barème de points des leads (réglé par l'administrateur)
      {
        path: 'score-leads',
        loadComponent: () => import('./pages/lead-scoring/lead-scoring.component').then(m => m.LeadScoringComponent),
        canActivate: [RoleGuard],
        data: { animation: 'LeadScoringPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] }
      },
      // Pilotage — parcours des dossiers arrivés, étape par étape (phase 6)
      {
        path: 'parcours',
        loadComponent: () => import('./pages/journey/journey.component').then(m => m.JourneyComponent),
        canActivate: [RoleGuard],
        data: { animation: 'JourneyPage', roles: ['ADMIN', 'MANAGER', 'SUPER_ADMIN'] }
      },
      { path: 'zones', redirectTo: '/plateforme/zones', pathMatch: 'full' },
      { path: 'usage-agences', redirectTo: '/plateforme/usage-agences', pathMatch: 'full' },
      { path: 'abonnements', redirectTo: '/plateforme/abonnements', pathMatch: 'full' },
      { path: 'parrainages', redirectTo: '/plateforme/parrainages', pathMatch: 'full' },
      { path: 'moderation', redirectTo: '/plateforme/moderation', pathMatch: 'full' },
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
      // Anciennes adresses des modèles WhatsApp.
      { path: 'workflow-admin/templates', redirectTo: 'parametres/modeles-whatsapp', pathMatch: 'prefix' },
      {
        path: 'workflow-admin',
        loadChildren: () => import('./pages/workflow-admin/workflow-admin.routes').then(m => m.WORKFLOW_ADMIN_ROUTES),
        // Règles des dossiers : configuration des étapes et automatisations, administrateurs seulement.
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
