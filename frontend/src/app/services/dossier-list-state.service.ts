import { Injectable } from '@angular/core';
import { Params } from '@angular/router';

/**
 * Filtres de la liste des dossiers tels qu'on les a laissés (type, étape, état).
 * La fiche s'en sert pour son lien « Dossiers » : on revient à la liste filtrée,
 * comme avec le bouton Précédent du navigateur (SF-03 EX-CRM-049).
 */
@Injectable({ providedIn: 'root' })
export class DossierListStateService {
  private params: Params = {};

  /** Paramètres d'adresse de la liste ; vide quand rien n'est filtré. */
  get query(): Params {
    return { ...this.params };
  }

  remember(filters: { type?: string | null; etape?: string | null; status?: string | null }): void {
    const kept: Params = {};
    if (filters.type) kept['type'] = filters.type;
    if (filters.etape) kept['etape'] = filters.etape;
    if (filters.status) kept['status'] = filters.status;
    this.params = kept;
  }
}
