import { Component, OnInit, inject } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';

/**
 * Lien court des alertes WhatsApp du propriétaire (`/p/c12`, `/p/d5`, `/p/m9`) : le modèle Meta n'a qu'une
 * variable en fin d'URL. « c » ouvre un contact, « d » une demande d'accompagnement, « m » le suivi d'un mandat, « b » un bien.
 */
@Component({
  selector: 'app-owner-link',
  standalone: true,
  template: '',
})
export class OwnerLinkComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  ngOnInit(): void {
    const ref = this.route.snapshot.paramMap.get('ref') ?? '';
    const match = /^([bcdm])(\d+)$/.exec(ref);
    const target = !match ? ['/proprietaire']
      : match[1] === 'c' ? ['/proprietaire/contacts', match[2]]
      : match[1] === 'b' ? ['/proprietaire/biens', match[2]]
      : match[1] === 'm' ? ['/proprietaire/mandats', match[2]]
      : ['/proprietaire/demandes', match[2]];
    this.router.navigate(target, { replaceUrl: true });
  }
}
