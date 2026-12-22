import { Routes } from '@angular/router';
import { VitrineHomeComponent } from './home/vitrine-home.component';
import { AgencesComponent } from './agences/agences.component';
import { PromoTeursComponent } from './promoteurs/promoteurs.component';
import { TarifsComponent } from './tarifs/tarifs.component';
import { DemoComponent } from './demo/demo.component';
import { ContactComponent } from './contact/contact.component';
import { RessourceHubComponent } from './ressources/ressource-hub.component';
import { RessourceArticleComponent } from './ressources/ressource-article.component';
import { FonctionsComponent } from './fonctions/fonctions.component';
import { RolePageComponent } from './roles/role-page.component';
import { ChangerOutilComponent } from './changer-outil/changer-outil.component';
import { SecuriteComponent } from './securite/securite.component';
import { NouveautesComponent } from './nouveautes/nouveautes.component';
import { IntegrationsComponent } from './integrations/integrations.component';
import { ApiDocComponent } from './api-doc/api-doc.component';
import { legalRoutes } from '../legal/legal.routes';
import { ParrainageComponent } from './parrainage/parrainage.component';
import { PartenairesComponent } from './partenaires/partenaires.component';
import { referralPagesOn } from './shared/vitrine-referral';

export const VITRINE_ROUTES: Routes = [
  { path: '',           component: VitrineHomeComponent },
  { path: 'agences',    component: AgencesComponent },
  { path: 'promoteurs', component: PromoTeursComponent },
  { path: 'tarifs',     component: TarifsComponent },
  { path: 'demo',       component: DemoComponent },
  { path: 'contact',    component: ContactComponent },
  // Vague 2 du plan « 5 CRM » : fonctions, pages par rôle, changer d'outil, sécurité et données.
  { path: 'fonctions',       component: FonctionsComponent },
  { path: 'pour/directeur-agence', component: RolePageComponent, data: { role: 'directeur-agence' } },
  { path: 'pour/agent',      component: RolePageComponent, data: { role: 'agent' } },
  { path: 'pour/promoteur',  redirectTo: 'promoteurs', pathMatch: 'full' },
  { path: 'changer-d-outil', component: ChangerOutilComponent },
  { path: 'securite',        component: SecuriteComponent },
  // Vague 3 : journal daté des nouveautés et liste des intégrations réelles.
  { path: 'nouveautes',      component: NouveautesComponent },
  { path: 'integrations',    component: IntegrationsComponent },
  { path: 'api',             component: ApiDocComponent },
  // Ressources du pied de page : centre d'aide, formation à l'outil, cours CRM.
  { path: 'aide',              component: RessourceHubComponent,     data: { collection: 'aide' } },
  { path: 'aide/:slug',        component: RessourceArticleComponent, data: { collection: 'aide' } },
  { path: 'formation',         component: RessourceHubComponent,     data: { collection: 'formation' } },
  { path: 'formation/:slug',   component: RessourceArticleComponent, data: { collection: 'formation' } },
  { path: 'cours-crm',         component: RessourceHubComponent,     data: { collection: 'cours-crm' } },
  { path: 'cours-crm/:slug',   component: RessourceArticleComponent, data: { collection: 'cours-crm' } },
  // Pages légales ouvertes depuis la vitrine : mêmes textes que le portail, mais sous /biz pour
  // garder l'en-tête et le pied de page de la vitrine.
  ...legalRoutes(),
  // Parrainage (SF-14) : pages présentes seulement quand le module est allumé.
  { path: 'parrainage', component: ParrainageComponent, canMatch: [referralPagesOn] },
  { path: 'partenaires', component: PartenairesComponent, canMatch: [referralPagesOn] },
];
