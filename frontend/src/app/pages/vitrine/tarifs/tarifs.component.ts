import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';

@Component({
    selector: 'app-tarifs',
    templateUrl: './tarifs.component.html',
    styleUrls: ['./tarifs.component.scss'],
    imports: [RouterLink]
})
export class TarifsComponent {
  annual = false;

  /**
   * « Essayer 14 jours » mène à l'inscription seulement quand l'essai libre-service est ouvert
   * (au lancement) ; d'ici là, les cartes mènent au formulaire de démo.
   */
  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  /**
   * Offre par paliers (lot 5) : mêmes prix que Paramètres → Abonnement (serveur : `Plan`). Toutes
   * les fonctions dans chaque palier ; seul le nombre d'utilisateurs change. Prix hors taxes.
   */
  /** Mêmes points clés sur chaque carte : toutes les fonctions sont dans chaque palier (décision du 13/12/2026). */
  private static readonly KEY_FEATURES = ['Toutes les fonctions incluses', 'Bourse aux mandats', 'WhatsApp Business dans le dossier client, pour toute l’équipe', 'CRM, pipeline, relances et visites réservées en ligne', 'Portail Atlas Immobilier et page de l’agence'];

  readonly plans = [
    {
      name: 'Essentiel',
      monthly: 690,
      annual: 552,
      note: 'HT par mois · 3 utilisateurs inclus',
      desc: 'Pour l’agence qui démarre',
      featured: false,
      features: ['3 utilisateurs inclus', ...TarifsComponent.KEY_FEATURES],
    },
    {
      name: 'Agence',
      monthly: 1290,
      annual: 1032,
      note: 'HT par mois · 10 utilisateurs inclus',
      desc: 'Pour les agences avec une équipe',
      featured: true,
      features: ['10 utilisateurs inclus', ...TarifsComponent.KEY_FEATURES],
    },
    {
      name: 'Réseau',
      monthly: 2490,
      annual: 1992,
      note: 'HT par mois · 30 utilisateurs inclus',
      desc: 'Pour les réseaux et grandes équipes',
      featured: false,
      features: ['30 utilisateurs inclus', ...TarifsComponent.KEY_FEATURES],
    },
  ];

  /**
   * Tableau « Voir toutes les fonctions » : uniquement des fonctions présentes dans le code et qui ne
   * dépendent pas des services d'IA (brain, ml-service). Toutes sont dans chaque palier ; seules les
   * limites changent. Laissés de côté tant qu'ils ne sont pas vérifiés : flux Mubawab / Avito,
   * darija et photos, plafond d'annonces, doublons, rapprochement acheteurs-biens, score.
   */
  readonly showAllFeatures = signal(false);
  readonly limits = [
    { label: 'Utilisateurs inclus', values: ['3', '10', '30'] },
    { label: 'Utilisateur en plus', values: ['99 MAD HT / mois', '99 MAD HT / mois', '99 MAD HT / mois'] },
  ];
  readonly featureGroups = [
    { title: 'Annonces', rows: ['Annonces et page de l’agence sur le portail Atlas Immobilier', 'Badge Pro Vérifié'] },
    { title: 'Contacts et dossiers', rows: ['Dossiers clients, pipeline et fil d’activité', 'Recherche, tâches et relances', 'Agenda, rendez-vous et export vers votre agenda', 'Réservation de visites en ligne', 'Accusé de réception automatique des contacts', 'Import des leads', 'Suggestions d’action sur les dossiers'] },
    { title: 'WhatsApp', rows: ['WhatsApp Business par l’API officielle de Meta, dans le dossier client'] },
    { title: 'Propriétaires et mandats', rows: ['Bourse aux mandats et profil de l’agence', 'Zones couvertes par l’agence', 'Espace propriétaire : suivi du mandat et des contacts', 'Espace client ouvert par un lien'] },
    { title: 'Équipe', rows: ['Rôles et droits par profil', 'Chaque agent ne voit que ses dossiers', 'Distribution automatique des leads', 'Validation des changements d’étape par un manager', 'Règles et modèles d’étapes'] },
    { title: 'Pilotage', rows: ['Tableau de bord et rapports', 'Rapports envoyés par e-mail', 'Gagnés / perdus', 'Parcours des dossiers étape par étape'] },
    { title: 'Vente', rows: ['Compromis et conditions suspensives'] },
    { title: 'Données et intégrations', rows: ['Export de vos données', 'Export des leads', 'Accès API'] },
  ];

  readonly addons = [
    { label: 'Utilisateur supplémentaire, sur tous les paliers', price: '99 MAD HT / mois' },
    { label: 'Abonnement annuel', price: '−20 %' },
    { label: 'Paiement par carte bancaire ou par virement sur facture', price: 'Au choix' },
    { label: 'Plus de 80 utilisateurs ou plusieurs agences', price: 'Nous contacter' },
  ];

  readonly faqs: { q: string; a: string; link?: { label: string; route: string } }[] = [
    { q: 'Comment fonctionne la période d\'essai ?', a: 'Vous avez 14 jours d\'essai gratuit, toutes fonctions comprises, sans carte bancaire. Choisissez votre palier avant la fin de l\'essai pour continuer sans interruption.' },
    { q: 'Que se passe-t-il si je ne paie pas à temps ?', a: 'Vous gardez un accès complet pendant 7 jours après l\'échéance. Ensuite, l\'agence passe en lecture seule : vos données restent visibles, vos annonces en ligne et les demandes de vos clients continuent d\'arriver, mais rien ne peut être créé ni modifié avant le règlement.' },
    { q: 'Puis-je changer de palier en cours d\'abonnement ?', a: 'Oui, à tout moment depuis Paramètres → Abonnement. Le nouveau palier s\'applique à la prochaine échéance.' },
    { q: 'Comment payer ?', a: 'Par carte bancaire (prélèvement automatique à chaque échéance) ou par virement : une facture en dirhams, TVA comprise, vous est envoyée avant chaque échéance avec le RIB d\'Atlas.' },
    { q: 'Proposez-vous des tarifs pour les groupes et réseaux ?', a: 'Le palier Réseau couvre 30 utilisateurs, et chaque utilisateur en plus coûte 99 MAD HT par mois. Au-delà, ou pour plusieurs agences, contactez notre équipe.' },
    { q: 'Quel est le délai de mise en service ?', a: 'Votre espace est opérationnel en moins de 24h. Notre équipe vous accompagne lors de la mise en route.' },
    // Questions d'achat (vague 1) : seulement ce que le code fait aujourd'hui.
    { q: 'Où sont mes données, et qui peut les voir ?', a: 'Les données de votre agence n\'appartiennent qu\'à elle. Chaque utilisateur n\'y accède que selon son rôle : un agent ne voit que ses dossiers. La double authentification protège les comptes. L\'hébergement et le traitement des données sont décrits dans la politique de confidentialité.', link: { label: 'Lire la politique de confidentialité', route: '/confidentialite' } },
    { q: 'Puis-je récupérer mes données et partir ?', a: 'Oui. Depuis Paramètres → Export des données, un administrateur télécharge toutes les données de l\'agence, et la liste des leads s\'exporte en CSV. L\'abonnement mensuel est sans engagement.', link: { label: 'Abonnement, factures et export des données', route: '/biz/aide/abonnement-et-export' } },
    { q: 'Comment passer de mon outil actuel à Atlas Immobilier ?', a: 'Vos leads s\'importent depuis un fichier CSV, avec un modèle à télécharger et l\'historique des imports. L\'import des annonces n\'existe pas encore : écrivez-nous et nous regarderons votre cas avec vous.', link: { label: 'Nous écrire', route: '/biz/contact' } },
    { q: 'Qui m\'aide si je bloque ?', a: 'Le centre d\'aide et la formation à l\'outil répondent aux questions courantes, pas à pas. Pour le reste, notre équipe vous répond par le formulaire de contact.', link: { label: 'Ouvrir le centre d\'aide', route: '/biz/aide' } },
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
