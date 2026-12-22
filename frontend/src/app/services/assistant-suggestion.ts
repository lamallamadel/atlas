import { signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { AssistantApiService, AssistantPage } from './assistant-api.service';

/**
 * Suggestion au Tab d'Atlas IA : demande la suite de la question après une courte pause, la montre
 * en gris après le curseur, Tab l'ajoute, Échap l'efface. Partagée par le panneau et la page d'accueil.
 */
export class AssistantSuggestionState {
  readonly completion = signal('');
  /** Texte pour lequel la suggestion a été donnée : elle ne vaut que pour lui. */
  private forText = '';
  private timer: ReturnType<typeof setTimeout> | null = null;
  private sub: Subscription | null = null;

  constructor(
    private readonly api: AssistantApiService,
    private readonly delayMs = 350,
  ) {}

  /** À chaque frappe : la suggestion en cours tombe, une nouvelle est demandée après la pause. */
  update(text: string, page: AssistantPage | null = null): void {
    this.cancel();
    if (this.completion() && text.length > this.forText.length && (this.forText + this.completion()).startsWith(text)) {
      // La personne tape ce qui était proposé : on garde le reste.
      this.completion.set((this.forText + this.completion()).slice(text.length));
      this.forText = text;
      if (this.completion()) return;
    }
    this.completion.set('');
    if (text.trim().length < 3 || text.length > 500 || /\n/.test(text)) return;
    this.timer = setTimeout(() => {
      this.sub = this.api.suggest(text, page).subscribe((c) => {
        this.forText = text;
        this.completion.set(c ?? '');
      });
    }, this.delayMs);
  }

  /** Tab : renvoie le texte complété, ou null s'il n'y a rien à ajouter pour ce texte. */
  accept(text: string): string | null {
    const c = this.completion();
    if (!c || text !== this.forText) return null;
    this.completion.set('');
    return text + c;
  }

  clear(): void {
    this.cancel();
    this.completion.set('');
  }

  destroy(): void {
    this.clear();
  }

  private cancel(): void {
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    this.sub?.unsubscribe();
    this.sub = null;
  }
}

/** Le texte gris doit tomber exactement sur la saisie : mêmes marges, bordure et police que la zone. */
export function ghostStyle(field: HTMLTextAreaElement): Record<string, string> {
  const cs = getComputedStyle(field);
  return {
    'box-sizing': 'border-box',
    padding: `${cs.paddingTop} ${cs.paddingRight} ${cs.paddingBottom} ${cs.paddingLeft}`,
    'border-style': 'solid',
    'border-color': 'transparent',
    'border-width': `${cs.borderTopWidth} ${cs.borderRightWidth} ${cs.borderBottomWidth} ${cs.borderLeftWidth}`,
    'font-family': cs.fontFamily,
    'font-size': cs.fontSize,
    'font-weight': cs.fontWeight,
    'line-height': cs.lineHeight,
    'letter-spacing': cs.letterSpacing,
  };
}
