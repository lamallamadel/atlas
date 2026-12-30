import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';
import { FEATURE_GROUPS } from '../shared/fonctions';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';
import { TranslatePipe } from '../../../i18n/t.pipe';

@Component({
    selector: 'app-tarifs',
    templateUrl: './tarifs.component.html',
    styleUrls: ['./tarifs.component.scss'],
    imports: [RouterLink, TranslatePipe]
})
export class TarifsComponent {
  annual = false;
  private readonly i18n = inject(PortalI18nService);

  /**
   * « Essayer 14 jours » mène à l'inscription seulement quand l'essai libre-service est ouvert
   * (au lancement) ; d'ici là, les cartes mènent au formulaire de démo.
   */
  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  /**
   * Grille par utilisateur (décision du 2026-12-29) : mêmes prix que Paramètres → Abonnement
   * (serveur : `Plan`). Quatre niveaux, un prix par utilisateur et par mois ; un niveau n'est lié à
   * aucun nombre d'agents. Les niveaux diffèrent par leurs fonctions (`PlanFeatures`) et leurs
   * quotas (`PlanLimits`). Prix hors taxes.
   */
  /**
   * Prix fondateur (décisions du 2026-12-14 et du 2026-12-29) : −50 % pendant les 12 premiers mois
   * payés, réservé aux 20 premières agences. Le serveur l'applique et compte les places
   * (`Plan.FOUNDER_MAX_AGENCIES`, `atlas.billing.founder-offer.enabled`) ; quand l'offre ferme,
   * passer `founderOffer` à false.
   */
  readonly founderOffer = true;
  readonly founderPercent = 50;
  readonly founderAgencies = 20;

  readonly plans = [
    {
      name: 'Essentiel',
      monthly: 119,
      annual: 95,
      note: 'HT par utilisateur et par mois',
      desc: 'Pour gagner des clients et des biens',
      featured: false,
      features: ['CRM, relances, agenda et visites', 'Annonces sur le portail Atlas Immobilier', 'WhatsApp Business dans le dossier client', 'Bourse aux mandats', 'Assistant Atlas IA rapide', '50 messages WhatsApp par utilisateur et par mois'],
    },
    {
      name: 'Agence',
      monthly: 189,
      annual: 151,
      note: 'HT par utilisateur et par mois',
      desc: 'Pour les agences avec une équipe',
      featured: true,
      features: ['Tout Essentiel, plus :', 'Photos et pièces jointes lues par l’IA', 'Espace client, logo et couleurs de l’agence', 'Réservation de visites en ligne, compromis', 'Gagnés / perdus, accès API et webhooks', '100 messages WhatsApp par utilisateur et par mois'],
    },
    {
      name: 'Premium',
      monthly: 249,
      annual: 199,
      note: 'HT par utilisateur et par mois',
      desc: 'Pour analyser finement et se démarquer',
      featured: false,
      features: ['Tout Agence, plus :', 'IA avancée : un dossier entier, les clauses du compromis', 'Parcours des dossiers étape par étape', 'Programmes neufs et lots', 'Assistance prioritaire', '150 messages WhatsApp par utilisateur et par mois'],
    },
    {
      name: 'Réseau',
      monthly: 299,
      annual: 239,
      note: 'HT par utilisateur et par mois',
      desc: 'Pour les réseaux et plusieurs équipes',
      featured: false,
      features: ['Tout Premium, plus :', 'IA avancée avec une réflexion plus poussée', 'Applications de l’agence reliées à l’API', 'Interlocuteur dédié et mise en route accompagnée', '200 messages WhatsApp par utilisateur et par mois'],
    },
  ];

  /**
   * Tableau « Voir toutes les fonctions » : même catalogue que la page Fonctions
   * (`shared/fonctions.ts`), avec le niveau à partir duquel chaque ligne est incluse.
   */
  readonly showAllFeatures = signal(false);
  readonly limits = [
    { label: 'Prix par utilisateur et par mois', values: ['119 MAD HT', '189 MAD HT', '249 MAD HT', '299 MAD HT'] },
    { label: 'Messages WhatsApp inclus, par utilisateur et par mois', values: ['50', '100', '150', '200'] },
    { label: 'Demandes à Atlas IA, par utilisateur et par mois', values: ['100', '500', '1 500, dont 100 avancées', '3 000, dont 150 avancées'] },
    { label: 'Stockage des photos et documents, par utilisateur', values: ['2 Go', '5 Go', '10 Go', '20 Go'] },
    { label: 'Annonces en ligne, par utilisateur', values: ['50', '200', 'Sans limite', 'Sans limite'] },
    { label: 'Propositions depuis la bourse aux mandats, par utilisateur et par mois', values: ['3', '10', '25', '50'] },
    { label: 'Campagnes actives', values: ['2', '20', 'Sans limite', 'Sans limite'] },
    { label: 'Accès API', values: ['Non inclus', '60 requêtes par minute', '600 requêtes par minute', '600 requêtes par minute'] },
  ];
  readonly featureGroups = FEATURE_GROUPS;

  /** Niveau à partir duquel une ligne du catalogue est incluse (0 = Essentiel … 3 = Réseau). */
  private static readonly ROW_LEVEL: Readonly<Record<string, number>> = {
    'Logo et couleurs de l’agence sur sa page, ses e-mails et ses documents': 1,
    'Réservation de visites en ligne': 1,
    'Appels avec le numéro de l’agence': 1,
    'Espace client ouvert par un lien': 1,
    'Chaque agent ne voit que ses dossiers': 1,
    'Validation des changements d’étape par un manager': 1,
    'Règles et modèles d’étapes': 1,
    'Gagnés / perdus': 1,
    'Compromis et conditions suspensives': 1,
    'Accès API et webhooks': 1,
    'Parcours des dossiers étape par étape': 2,
    'Applications de l’agence reliées à l’API, autorisations retirables': 3,
  };

  /** La ligne est incluse dans le niveau d'indice {@code level}. */
  included(row: string, level: number): boolean {
    return level >= (TarifsComponent.ROW_LEVEL[row] ?? 0);
  }

  readonly addons = [
    { label: 'Prix par utilisateur : le prix du niveau multiplié par vos utilisateurs, sans minimum', price: 'Par utilisateur' },
    { label: 'Prix fondateur, réservé aux 20 premières agences qui s’abonnent', price: '−50 % pendant 12 mois' },
    { label: 'Abonnement annuel', price: '−20 %' },
    { label: 'Pack de 500 messages WhatsApp en plus, valable le mois où il est ajouté', price: '250 MAD HT' },
    { label: 'Paiement par carte bancaire ou par virement sur facture', price: 'Au choix' },
  ];

  readonly faqs: { q: string; a: string; link?: { label: string; route: string } }[] = [
    { q: 'Comment fonctionne la période d\'essai ?', a: 'Vous avez 14 jours d\'essai gratuit, toutes fonctions comprises, sans carte bancaire. Choisissez votre niveau et votre nombre d\'utilisateurs avant la fin de l\'essai pour continuer sans interruption.' },
    { q: 'Comment est calculé le prix ?', a: 'Vous payez le prix du niveau multiplié par le nombre d\'utilisateurs de l\'agence. Par exemple, 5 utilisateurs en Agence paient 945 MAD HT par mois. Chaque niveau est ouvert à toutes les agences, quel que soit leur nombre d\'agents, et les quotas inclus se multiplient avec les utilisateurs.' },
    { q: 'Que se passe-t-il si je ne paie pas à temps ?', a: 'Vous gardez un accès complet pendant 7 jours après l\'échéance. Ensuite, l\'agence passe en lecture seule : vos données restent visibles, vos annonces en ligne et les demandes de vos clients continuent d\'arriver, mais rien ne peut être créé ni modifié avant le règlement.' },
    { q: 'Puis-je changer de niveau ou d\'utilisateurs en cours d\'abonnement ?', a: 'Oui, à tout moment depuis Paramètres → Abonnement. Le nouveau niveau ou le nouveau nombre d\'utilisateurs s\'applique à la prochaine échéance.' },
    { q: 'Comment fonctionne le prix fondateur ?', a: 'Les 20 premières agences qui choisissent leur niveau paient moitié prix pendant leurs 12 premiers mois payés, à partir de la fin de l\'essai. La remise s\'ajoute à celle de l\'abonnement annuel. Ensuite, le prix du niveau s\'applique. Une fois les 20 places prises, l\'offre se ferme.' },
    { q: 'Comment payer ?', a: 'Par carte bancaire (prélèvement automatique à chaque échéance) ou par virement : une facture en dirhams, TVA comprise, vous est envoyée avant chaque échéance avec le RIB d\'Atlas.' },
    { q: 'Proposez-vous des tarifs pour les groupes et réseaux ?', a: 'Le prix reste par utilisateur, sans plafond : un réseau prend le niveau qu\'il veut pour tous ses utilisateurs. Pour plusieurs agences dans un même compte, contactez notre équipe.' },
    { q: 'Quel est le délai de mise en service ?', a: 'Votre espace est opérationnel en moins de 24h. Notre équipe vous accompagne lors de la mise en route.' },
    // Questions d'achat (vague 1) : seulement ce que le code fait aujourd'hui.
    { q: 'Où sont mes données, et qui peut les voir ?', a: 'Les données de votre agence n\'appartiennent qu\'à elle. Chaque utilisateur n\'y accède que selon son rôle : un agent ne voit que ses dossiers. La double authentification protège les comptes. L\'hébergeur et le lieu d\'hébergement seront indiqués sur la page Sécurité et données avant l\'ouverture de la plateforme.', link: { label: 'Sécurité et données', route: '/biz/securite' } },
    { q: 'Puis-je récupérer mes données et partir ?', a: 'Oui. Depuis Paramètres → Export des données, un administrateur télécharge toutes les données de l\'agence, et la liste des leads s\'exporte en CSV. L\'abonnement mensuel est sans engagement.', link: { label: 'Abonnement, factures et export des données', route: '/biz/aide/abonnement-et-export' } },
    { q: 'Comment passer de mon outil actuel à Atlas Immobilier ?', a: 'Vos leads s\'importent depuis un fichier CSV, et vos annonces avec leurs propriétaires depuis Excel ou CSV, en gardant vos colonnes. La page Changer d\'outil donne la marche à suivre. Pour l\'historique des échanges et les documents, écrivez-nous : nous regarderons votre cas avec vous.', link: { label: 'Changer d\'outil', route: '/biz/changer-d-outil' } },
    { q: 'Qui m\'aide si je bloque ?', a: 'Le centre d\'aide et la formation à l\'outil répondent aux questions courantes, pas à pas. Pour le reste, notre équipe vous répond par le formulaire de contact.', link: { label: 'Ouvrir le centre d\'aide', route: '/biz/aide' } },
  ];

  openFaqs = new Set<number>();

  toggleFaq(i: number): void {
    if (this.openFaqs.has(i)) this.openFaqs.delete(i);
    else this.openFaqs.add(i);
  }

  /**
   * « 1 290 » ; en arabe « 1.290 », une espace couperait le nombre en lecture de droite à gauche.
   * Un prix avec des centimes (prix fondateur : 94,50) garde ses deux décimales.
   */
  fmt(n: number | null): string {
    if (n === null) return '';
    if (!Number.isInteger(n)) {
      return this.i18n.isArabic()
        ? n.toFixed(2).replace('.', ',')
        : new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(n).replace(/\u202f/g, '\u00a0');
    }
    return this.i18n.isArabic() ? this.i18n.num(n) : new Intl.NumberFormat('fr-FR').format(n).replace(/\u202f/g, '\u00a0');
  }

  get price() { return (p: typeof this.plans[0]) => this.annual ? p.annual : p.monthly; }

  /** Prix par utilisateur des 12 premiers mois avec le prix fondateur, au centime comme sur la facture. */
  founderPrice(p: typeof this.plans[0]): number {
    return Math.round(this.price(p) * (100 - this.founderPercent)) / 100;
  }
}
