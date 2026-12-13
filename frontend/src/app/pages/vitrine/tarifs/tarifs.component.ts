import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
    selector: 'app-tarifs',
    templateUrl: './tarifs.component.html',
    styleUrls: ['./tarifs.component.scss'],
    imports: [RouterLink]
})
export class TarifsComponent {
  annual = false;

  /**
   * Offre par paliers (lot 5) : mêmes prix que Paramètres → Abonnement (serveur : `Plan`). Toutes
   * les fonctions dans chaque palier ; seul le nombre d'utilisateurs change. Prix hors taxes.
   */
  readonly plans = [
    {
      name: 'Essentiel',
      monthly: 690,
      annual: 552,
      note: 'HT par mois · 3 utilisateurs inclus',
      desc: 'Pour l’agence qui démarre',
      featured: false,
      features: ['3 utilisateurs', 'Annonces illimitées', 'CRM, pipeline et relances', 'Portail Atlas et page de l’agence', 'WhatsApp Business et diffusion Mubawab / Avito', 'Visites réservées en ligne'],
      cta: 'Essayer 14 jours'
    },
    {
      name: 'Agence',
      monthly: 1290,
      annual: 1032,
      note: 'HT par mois · 10 utilisateurs inclus',
      desc: 'Pour les agences avec une équipe',
      featured: true,
      features: ['10 utilisateurs', 'Toutes les fonctions d’Essentiel', 'Distribution des leads dans l’équipe', 'Bourse aux mandats', 'Score de conversion et parcours client', 'Gagnés / perdus'],
      cta: 'Essayer 14 jours'
    },
    {
      name: 'Réseau',
      monthly: 2490,
      annual: 1992,
      note: 'HT par mois · 30 utilisateurs inclus',
      desc: 'Pour les réseaux et grandes équipes',
      featured: false,
      features: ['30 utilisateurs', 'Toutes les fonctions d’Agence', 'Accès réservé à ses dossiers par agent', 'Accès API', 'Accompagnement à la mise en route'],
      cta: 'Essayer 14 jours'
    },
  ];

  readonly addons = [
    { label: 'Utilisateur supplémentaire, sur tous les paliers', price: '99 MAD HT / mois' },
    { label: 'Abonnement annuel', price: '−20 %' },
    { label: 'Paiement par carte bancaire ou par virement sur facture', price: 'Au choix' },
    { label: 'Plus de 80 utilisateurs ou plusieurs agences', price: 'Nous contacter' },
  ];

  readonly faqs = [
    { q: 'Comment fonctionne la période d\'essai ?', a: 'Vous avez 14 jours d\'essai gratuit, toutes fonctions comprises, sans carte bancaire. Choisissez votre palier avant la fin de l\'essai pour continuer sans interruption.' },
    { q: 'Que se passe-t-il si je ne paie pas à temps ?', a: 'Vous gardez un accès complet pendant 7 jours après l\'échéance. Ensuite, l\'agence passe en lecture seule : vos données restent visibles, vos annonces en ligne et les demandes de vos clients continuent d\'arriver, mais rien ne peut être créé ni modifié avant le règlement.' },
    { q: 'Puis-je changer de palier en cours d\'abonnement ?', a: 'Oui, à tout moment depuis Paramètres → Abonnement. Le nouveau palier s\'applique à la prochaine échéance.' },
    { q: 'Comment payer ?', a: 'Par carte bancaire (prélèvement automatique à chaque échéance) ou par virement : une facture en dirhams, TVA comprise, vous est envoyée avant chaque échéance avec le RIB d\'Atlas.' },
    { q: 'Proposez-vous des tarifs pour les groupes et réseaux ?', a: 'Le palier Réseau couvre 30 utilisateurs, et chaque utilisateur en plus coûte 99 MAD HT par mois. Au-delà, ou pour plusieurs agences, contactez notre équipe.' },
    { q: 'Quel est le délai de mise en service ?', a: 'Votre espace est opérationnel en moins de 24h. Notre équipe vous accompagne lors de la mise en route.' },
  ];

  openFaqs = new Set<number>();

  toggleFaq(i: number): void {
    if (this.openFaqs.has(i)) this.openFaqs.delete(i);
    else this.openFaqs.add(i);
  }

  /** « 1 290 » */
  fmt(n: number | null): string {
    return n === null ? '' : new Intl.NumberFormat('fr-FR').format(n).replace(/\u202f/g, '\u00a0');
  }

  get price() { return (p: typeof this.plans[0]) => this.annual ? p.annual : p.monthly; }
}
