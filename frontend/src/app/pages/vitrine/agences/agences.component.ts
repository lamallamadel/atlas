import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
    selector: 'app-agences',
    templateUrl: './agences.component.html',
    styleUrls: ['./agences.component.scss'],
    imports: [RouterLink]
})
export class AgencesComponent {
  readonly features = [
    { icon: '📋', title: 'Tableau de bord agence', desc: 'Gérez vos agents, annonces et performances depuis un espace centralisé.' },
    { icon: '🏷️', title: 'Badge Pro Vérifié', desc: 'Obtenez le badge de confiance visible par tous les acheteurs sur le portail.' },
    { icon: '👥', title: 'Multi-agents', desc: 'Ajoutez vos agents, chacun avec ses accès et ses droits selon son profil.' },
    { icon: '🤝', title: 'Bourse aux mandats', desc: 'Recevez les demandes des propriétaires qui cherchent une agence dans votre ville et proposez-leur vos services.' },
    { icon: '📊', title: 'Rapports automatiques', desc: 'Rapports hebdomadaires de performance envoyés automatiquement par email.' },
    { icon: '🔗', title: 'Flux vers les portails', desc: 'Atlas Immobilier produit un flux de vos annonces pour Mubawab et Avito, en plus du portail Atlas Immobilier.' },
  ];
}
