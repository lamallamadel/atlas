import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Meta, Title } from '@angular/platform-browser';
import { NOUVEAUTES, formatNouveauteDate } from '../shared/nouveautes';

/** Page « Nouveautés » (vague 3 du plan « 5 CRM », action 14) : voir `shared/nouveautes.ts`. */
@Component({
  selector: 'app-nouveautes',
  templateUrl: './nouveautes.component.html',
  styleUrls: ['./nouveautes.component.scss'],
  imports: [RouterLink],
})
export class NouveautesComponent {
  readonly entries = NOUVEAUTES;
  readonly date = formatNouveauteDate;

  constructor() {
    inject(Title).setTitle('Nouveautés — Atlas Immobilier');
    inject(Meta).updateTag({
      name: 'description',
      content: 'Ce qui change dans Atlas Immobilier, daté : nouvelles fonctions, aide et sécurité.',
    });
  }
}
