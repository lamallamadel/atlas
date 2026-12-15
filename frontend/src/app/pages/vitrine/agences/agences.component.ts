import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { MarocBandComponent } from '../shared/maroc-band.component';
import { ProductCapturesComponent } from '../shared/product-captures.component';
import { CaptureKey } from '../shared/captures';
import { ProductVideosComponent } from '../shared/product-videos.component';
import { VideoKey } from '../shared/videos';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';

@Component({
    selector: 'app-agences',
    templateUrl: './agences.component.html',
    styleUrls: ['./agences.component.scss'],
    imports: [RouterLink, MarocBandComponent, ProductCapturesComponent, ProductVideosComponent, TranslatePipe]
})
export class AgencesComponent {
  /** Bénéfice d'abord, fonction ensuite ; rien que le code ne fasse. */
  readonly features = [
    { icon: '🤝', title: 'Des mandats en plus', desc: 'La bourse aux mandats vous montre les propriétaires de votre ville qui cherchent une agence ; vous leur faites votre proposition.' },
    { icon: '💬', title: 'Toute l’équipe sur WhatsApp', desc: 'WhatsApp Business dans le dossier de chaque client : l’historique reste dans le dossier, visible par l’équipe.' },
    { icon: '👥', title: 'Des leads distribués et suivis', desc: 'Chaque lead est attribué à un agent, avec ses relances ; chaque agent ne voit que ses dossiers.' },
    { icon: '🔗', title: 'Vos annonces partout', desc: 'Portail Atlas Immobilier avec la page de l’agence, et un flux de vos annonces pour Mubawab et Avito.' },
    { icon: '🏷️', title: 'La confiance des acheteurs', desc: 'Le badge Pro Vérifié, visible par tous les acheteurs sur le portail.' },
    { icon: '📊', title: 'Une agence pilotée', desc: 'Tableau de bord et rapports hebdomadaires envoyés par e-mail, pour voir ce qui marche.' },
  ];

  readonly captureKeys: CaptureKey[] = ['pipeline', 'dossier-whatsapp', 'bourse', 'agenda', 'tableau-de-bord'];
  readonly videoKeys: VideoKey[] = ['demo-agence'];

  /** Essai libre-service : désactivé jusqu'au lancement (voir `shared/vitrine-trial.ts`). */
  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;
}
