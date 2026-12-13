import { Routes } from '@angular/router';
import { VitrineHomeComponent } from './home/vitrine-home.component';
import { AgencesComponent } from './agences/agences.component';
import { PromoTeursComponent } from './promoteurs/promoteurs.component';
import { TarifsComponent } from './tarifs/tarifs.component';
import { DemoComponent } from './demo/demo.component';
import { ContactComponent } from './contact/contact.component';
import { RessourceHubComponent } from './ressources/ressource-hub.component';
import { RessourceArticleComponent } from './ressources/ressource-article.component';

export const VITRINE_ROUTES: Routes = [
  { path: '',           component: VitrineHomeComponent },
  { path: 'agences',    component: AgencesComponent },
  { path: 'promoteurs', component: PromoTeursComponent },
  { path: 'tarifs',     component: TarifsComponent },
  { path: 'demo',       component: DemoComponent },
  { path: 'contact',    component: ContactComponent },
  // Ressources du pied de page : centre d'aide, formation à l'outil, cours CRM.
  { path: 'aide',              component: RessourceHubComponent,     data: { collection: 'aide' } },
  { path: 'aide/:slug',        component: RessourceArticleComponent, data: { collection: 'aide' } },
  { path: 'formation',         component: RessourceHubComponent,     data: { collection: 'formation' } },
  { path: 'formation/:slug',   component: RessourceArticleComponent, data: { collection: 'formation' } },
  { path: 'cours-crm',         component: RessourceHubComponent,     data: { collection: 'cours-crm' } },
  { path: 'cours-crm/:slug',   component: RessourceArticleComponent, data: { collection: 'cours-crm' } },
];
