import { afterRenderEffect, DestroyRef, Directive, ElementRef, inject } from '@angular/core';
import { AgencyAccessService } from '../services/agency-access.service';

/**
 * Bouton qui crée ou modifie quelque chose. Quand l'agence est en lecture seule, le clic est
 * arrêté avant tout formulaire ou appel, le bouton est annoncé indisponible (`aria-disabled`, il
 * reste atteignable au clavier) et son infobulle dit pourquoi et quoi faire selon le rôle.
 * Marche sur un `<button>` comme sur un composant qui en contient un (`ds-button`, `ds-empty-state`).
 */
@Directive({
  selector: '[appWriteAction]',
  standalone: true,
})
export class WriteActionDirective {
  private readonly access = inject(AgencyAccessService);
  private readonly host: HTMLElement = inject(ElementRef<HTMLElement>).nativeElement;
  private ownTitle: string | null = null;

  constructor() {
    const block = (event: Event) => {
      if (!this.access.readOnly()) return;
      event.preventDefault();
      event.stopImmediatePropagation();
    };
    // Phase de capture sur l'hôte : passe avant le gestionnaire du bouton intérieur.
    this.host.addEventListener('click', block, true);
    inject(DestroyRef).onDestroy(() => this.host.removeEventListener('click', block, true));

    afterRenderEffect(() => this.apply(this.access.readOnly(), this.access.reason()));
  }

  private target(): HTMLElement {
    return this.host instanceof HTMLButtonElement || this.host instanceof HTMLAnchorElement
      ? this.host
      : (this.host.querySelector('button, a[href]') as HTMLElement | null) ?? this.host;
  }

  private apply(readOnly: boolean, reason: string): void {
    const el = this.target();
    this.host.classList.toggle('app-write-blocked', readOnly);
    if (readOnly) {
      if (el.getAttribute('aria-disabled') !== 'true') {
        this.ownTitle = el.getAttribute('title');
      }
      el.setAttribute('aria-disabled', 'true');
      el.setAttribute('title', reason);
    } else if (el.getAttribute('aria-disabled') === 'true') {
      el.removeAttribute('aria-disabled');
      if (this.ownTitle) el.setAttribute('title', this.ownTitle);
      else el.removeAttribute('title');
    }
  }
}
