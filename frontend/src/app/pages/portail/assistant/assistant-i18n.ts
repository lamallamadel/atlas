import { Injectable, inject } from '@angular/core';
import { PortalI18nService } from '../../../i18n/portal-i18n.service';

/**
 * Langue de la fenêtre de l'assistant (SF-33, EX-AGT-047) : celle de la page, sauf l'arabe quand
 * l'assistant ne le parle pas ici. Sur le domaine d'une agence, son administrateur choisit les
 * langues ; l'arabe retiré, la fenêtre répond en français dans une page qui reste en arabe.
 *
 * La fenêtre fournit ce service à la place de celui du portail : ses textes, ses nombres et ses
 * prix le suivent, le reste de la page ne change pas.
 */
@Injectable()
export class AssistantI18n extends PortalI18nService {
  /** Service de la page : celui du portail, ou celui de l'essai dans l'espace Pro. */
  private readonly page = inject(PortalI18nService, { skipSelf: true });
  private spoken: () => readonly string[] | null | undefined = () => null;

  /** Langues que le serveur annonce ; rien d'annoncé : toutes celles du portail. */
  speaks(languages: () => readonly string[] | null | undefined): void {
    this.spoken = languages;
  }

  override isArabic(): boolean {
    const languages = this.spoken();
    return this.page.isArabic() && (!languages || languages.includes('ar'));
  }

  /** La page est en arabe et la fenêtre répond en français : elle se lit de gauche à droite. */
  frenchInAnArabicPage(): boolean {
    return this.page.isArabic() && !this.isArabic();
  }
}
