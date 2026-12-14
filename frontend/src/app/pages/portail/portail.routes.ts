import { Routes } from '@angular/router';
import { PortailHomeComponent } from './home/portail-home.component';
import { RechercheComponent } from './recherche/recherche.component';
import { AnnonceDetailComponent } from './annonce-detail/annonce-detail.component';
import { LegalPageComponent } from '../legal/legal-page.component';
import { ConsentementComponent } from './consentement/consentement.component';
import { agencyDomainGuard } from './agency-domain.guard';
import { ContactConversationComponent } from './contact-conversation/contact-conversation.component';

export const PORTAIL_ROUTES: Routes = [
  // Marque blanche (SF-13) : sur le domaine propre d'une agence, l'accueil ouvre sa page.
  { path: '', component: PortailHomeComponent, canActivate: [agencyDomainGuard] },
  { path: 'recherche', component: RechercheComponent },
  { path: 'annonces/:id', component: AnnonceDetailComponent },
  // Lot 4 : page publique d'une agence (/agences/<nom>-<clé>).
  { path: 'agences/:slug', loadComponent: () => import('./agence/agency-page.component').then(m => m.AgencyPageComponent) },
  // Programmes neufs publiés : visite 3D, simulateur de crédit, réservation en ligne d'un lot.
  { path: 'programmes', loadComponent: () => import('./programmes/programmes-list.component').then(m => m.ProgrammesListComponent) },
  { path: 'programmes/:id', loadComponent: () => import('./programmes/programme-page.component').then(m => m.ProgrammePageComponent) },
  // Pages légales communes au portail et à la vitrine (brouillons tant que l'entité n'est pas créée).
  { path: 'mentions-legales', component: LegalPageComponent, data: { doc: 'mentions-legales' } },
  { path: 'confidentialite', component: LegalPageComponent, data: { doc: 'confidentialite' } },
  { path: 'conditions-utilisation', component: LegalPageComponent, data: { doc: 'conditions-utilisation' } },
  { path: 'conditions-abonnement', component: LegalPageComponent, data: { doc: 'conditions-abonnement' } },
  { path: 'cookies', component: LegalPageComponent, data: { doc: 'cookies' } },
  { path: 'consentement/:token', component: ConsentementComponent },
  // Cas d'usage n°1 : le prospect suit son échange avec un propriétaire (lien reçu par WhatsApp ou e-mail).
  { path: 'contact/:token', component: ContactConversationComponent },
  // Carte des prix : prix affichés au m², par ville et par quartier.
  { path: 'prix', loadComponent: () => import('./prix/price-map.component').then(m => m.PriceMapComponent) },
  // Badge « Vérifié Atlas » des annonces diffusées sur Mubawab et Avito.
  { path: 'verifie/:id', loadComponent: () => import('./verifie/listing-verification.component').then(m => m.ListingVerificationComponent) },
  // Alertes WhatsApp sans compte : lien de gestion reçu dans chaque message.
  // Visite réservée en ligne : lien personnel reçu avec la confirmation (voir, annuler).
  // Espace client : lien personnel envoyé par l'agence depuis le dossier.
  { path: 'espace-client/:token', loadComponent: () => import('./espace-client/client-space.component').then(m => m.ClientSpaceComponent) },
  { path: 'visite/:token', loadComponent: () => import('./visite/visit-booking.component').then(m => m.VisitBookingComponent) },
  { path: 'alertes/:token', loadComponent: () => import('./alertes/portal-alert.component').then(m => m.PortalAlertComponent) },
];
