import { DOCUMENT } from '@angular/common';
import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { vitrinePageMeta } from '../shared/page-meta';
import { API_ERRORS, API_EVENTS, API_ROUTES, DELIVERY_EXAMPLE, OAUTH_SCOPES, OAUTH_STEPS } from './api-doc.content';
import { environment } from '../../../../environments/environment';

/**
 * Page publique « API d'Atlas Immobilier » (`/biz/api`, SF-20 lot 3.5, EX-API-016) : une route par
 * carte avec son exemple, puis le format de chaque événement. Page pour les développeurs, en
 * français seulement (comme les pages légales). Les exemples s'affichent par interpolation :
 * Angular échappe tout.
 */
@Component({
  selector: 'app-api-doc',
  templateUrl: './api-doc.component.html',
  styleUrls: ['./api-doc.component.scss'],
  imports: [RouterLink],
})
export class ApiDocComponent {
  readonly routes = API_ROUTES;
  readonly events = API_EVENTS;
  readonly errors = API_ERRORS;
  readonly delivery = DELIVERY_EXAMPLE;
  readonly oauthScopes = OAUTH_SCOPES;
  readonly oauthSteps = OAUTH_STEPS;
  /** Serveur de connexion qui délivre les jetons des applications. */
  readonly issuer = environment.oidc.issuer;
  /** Adresse de cet espace Atlas, pour la variable $ATLAS des exemples. */
  readonly origin = inject(DOCUMENT).location?.origin ?? '';

  constructor() {
    vitrinePageMeta(() => ({
      title: 'API publique',
      description: 'Relier vos outils à Atlas Immobilier : créer des leads, lire annonces et rendez-vous, recevoir les événements de l’agence par webhook.',
    }));
  }

  anchor(path: string): string {
    return 'route-' + path.replace(/[^a-z0-9]+/gi, '-').replace(/^-|-$/g, '').toLowerCase();
  }
}
