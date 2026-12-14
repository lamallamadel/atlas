import { Component, OnInit, AfterViewInit, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PortailService } from '../../../services/portail.service';
import { MIN_AGENCIES_SHOWN, MIN_LISTINGS_SHOWN } from '../../portail/home/portail-home.component';
import { MarocBandComponent } from '../shared/maroc-band.component';
import { ProductCapturesComponent } from '../shared/product-captures.component';
import { CaptureKey } from '../shared/captures';
import { ProductVideosComponent } from '../shared/product-videos.component';
import { VideoKey } from '../shared/videos';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';

@Component({
    selector: 'app-vitrine-home',
    templateUrl: './vitrine-home.component.html',
    styleUrls: ['./vitrine-home.component.scss'],
    imports: [RouterLink, MarocBandComponent, ProductCapturesComponent, ProductVideosComponent, TranslatePipe]
})
export class VitrineHomeComponent implements OnInit, AfterViewInit {
  /**
   * Chiffres lus en base (`/api/v1/portal/overview`), montrés seulement s'ils sont parlants. Les
   * anciens « 150+ », « 1 200+ », « 98 % de satisfaction » et « 40 % de gain de temps » étaient
   * inventés : rien ne mesure ni la satisfaction ni le temps gagné.
   */
  stats: { value: number; label: string }[] = [];

  /** Cartes écrites en bénéfices ; chaque phrase repose sur une fonction présente dans le code. */
  readonly features = [
    { icon: 'users', title: 'Aucun lead oublié', desc: 'Chaque demande crée un dossier, attribué automatiquement à un agent, avec ses relances et ses rendez-vous.' },
    { icon: 'zap', title: 'WhatsApp dans le dossier', desc: 'Toute l’équipe écrit au client sur WhatsApp Business, et l’historique reste dans son dossier.' },
    { icon: 'target', title: 'Des mandats en plus', desc: 'La bourse aux mandats vous montre les propriétaires de votre ville qui cherchent une agence.' },
    { icon: 'calendar', title: 'Des visites sans aller-retour', desc: 'Les clients réservent une visite en ligne, et chaque rendez-vous s’exporte vers votre agenda.' },
    { icon: 'shield', title: 'Une agence qui inspire confiance', desc: 'Badge Pro Vérifié et page de votre agence sur le portail Atlas Immobilier.' },
    { icon: 'chart', title: 'Une équipe pilotée', desc: 'Tableau de bord, rapports envoyés par e-mail et gagnés / perdus, pour voir ce qui marche.' },
  ];

  readonly captureKeys: CaptureKey[] = ['pipeline', 'dossier-whatsapp', 'bourse', 'tableau-de-bord'];

  /** Vidéos de présentation (vague 2) : cachées en production tant qu'elles ne sont pas tournées. */
  readonly videoKeys: VideoKey[] = ['presentation-fr', 'presentation-darija'];

  /** Pages par rôle (vague 2). */
  readonly roles = [
    { label: 'Directeur d’agence', route: '/biz/pour/directeur-agence' },
    { label: 'Agent', route: '/biz/pour/agent' },
    { label: 'Promoteur', route: '/biz/promoteurs' },
  ];

  /** Essai libre-service : désactivé jusqu'au lancement (voir `shared/vitrine-trial.ts`). */
  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  private readonly portail = inject(PortailService);
  /** Textes en arabe quand cette langue est choisie (page traduite, voir `vitrine-messages.ar.ts`). */
  readonly i18n = inject(PortalI18nService);

  ngOnInit(): void {
    this.portail.getOverview().subscribe({
      next: o => {
        this.stats = [
          ...(o.listings >= MIN_LISTINGS_SHOWN ? [{ value: o.listings, label: 'Annonces publiées' }] : []),
          ...(o.verifiedAgencies >= MIN_AGENCIES_SHOWN ? [{ value: o.verifiedAgencies, label: 'Agences vérifiées' }] : []),
        ];
      },
      error: () => { this.stats = []; },
    });
  }

  ngAfterViewInit(): void {
    setTimeout(() => this.initReveals(), 100);
  }

  private initReveals(): void {
    const els = document.querySelectorAll('.at-reveal');
    const obs = new IntersectionObserver(entries => {
      entries.forEach(e => { if (e.isIntersecting) { e.target.classList.add('visible'); obs.unobserve(e.target); } });
    }, { threshold: 0.08 });
    els.forEach(el => obs.observe(el));
  }

}
