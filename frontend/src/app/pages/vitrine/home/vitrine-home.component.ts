import { Component, OnInit, AfterViewInit, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { PortailService } from '../../../services/portail.service';
import { MIN_AGENCIES_SHOWN, MIN_LISTINGS_SHOWN } from '../../portail/home/portail-home.component';

@Component({
    selector: 'app-vitrine-home',
    templateUrl: './vitrine-home.component.html',
    styleUrls: ['./vitrine-home.component.scss'],
    imports: [RouterLink]
})
export class VitrineHomeComponent implements OnInit, AfterViewInit {
  billingAnnual = false;

  /**
   * Chiffres lus en base (`/api/v1/portal/overview`), montrés seulement s'ils sont parlants. Les
   * anciens « 150+ », « 1 200+ », « 98 % de satisfaction » et « 40 % de gain de temps » étaient
   * inventés : rien ne mesure ni la satisfaction ni le temps gagné.
   */
  stats: { value: string; label: string }[] = [];

  readonly features = [
    { icon: 'target', title: 'Portail partenaire', desc: 'Publiez vos annonces sur le portail Atlas Immobilier avec diffusion multi-canale intégrée.' },
    { icon: 'users', title: 'CRM immobilier', desc: "Gérez vos prospects, dossiers et rendez-vous depuis un espace centralisé. Suivi complet du cycle de vente." },
    { icon: 'calendar', title: 'Agenda intelligent', desc: 'Planifiez visites et rappels. Synchronisation avec vos calendriers existants.' },
    { icon: 'chart', title: 'Analytiques', desc: "Tableaux de bord de performance : vues d'annonces, leads, conversions, tendances marché." },
    { icon: 'shield', title: 'Badge Pro Vérifié', desc: 'Obtenez le badge de confiance Atlas Immobilier. Vos annonces sont mises en avant auprès des acheteurs.' },
    { icon: 'zap', title: 'Diffusion WhatsApp', desc: 'Envoyez des annonces et relances directement par WhatsApp Business depuis la plateforme.' },
  ];


  private readonly portail = inject(PortailService);

  constructor(private router: Router) {}

  ngOnInit(): void {
    this.portail.getOverview().subscribe({
      next: o => {
        const nf = new Intl.NumberFormat('fr-FR');
        this.stats = [
          ...(o.listings >= MIN_LISTINGS_SHOWN ? [{ value: nf.format(o.listings), label: 'Annonces publiées' }] : []),
          ...(o.verifiedAgencies >= MIN_AGENCIES_SHOWN ? [{ value: nf.format(o.verifiedAgencies), label: 'Agences vérifiées' }] : []),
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

  goToDemo(): void { this.router.navigate(['/biz/demo']); }
}
