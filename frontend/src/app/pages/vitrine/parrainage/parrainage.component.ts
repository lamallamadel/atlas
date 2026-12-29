import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { vitrinePageMeta } from '../shared/page-meta';
import { REFERRAL_CODE_UNKNOWN, REFERRAL_CODE_VALID, referralCodeCheck } from '../shared/vitrine-referral';

/**
 * Vitrine → Parrainage (SF-14) : ce qu'une agence cliente gagne à recommander Atlas Immobilier.
 * Page présente seulement quand `environment.referral` est allumé. Les durées et plafonds
 * reprennent les réglages par défaut du serveur (atlas.referral.*) : à changer ici en même temps.
 */
@Component({
  selector: 'app-parrainage',
  imports: [FormsModule, RouterLink, TranslatePipe],
  template: `
    <section class="at-page-hero"><div class="at-container at-page-hero-content">
      <p class="at-page-hero-eyebrow">{{ 'Parrainage' | t }}</p>
      <h1 class="at-page-hero-title">{{ 'Recommandez Atlas Immobilier à une agence' | t }}</h1>
      <p class="at-page-hero-lead">{{ 'Un mois d’abonnement offert pour vous, un essai de 30 jours pour l’agence que vous recommandez.' | t }}</p>
    </div></section>

    <section class="at-section"><div class="at-container">
      <ol class="pr-steps" role="list">
        @for (s of steps; track s.title; let i = $index) {
          <li class="at-card pr-step">
            <span class="pr-num" aria-hidden="true">{{ i + 1 }}</span>
            <h2 class="at-card-title">{{ s.title | t }}</h2>
            <p>{{ s.text | t }}</p>
          </li>
        }
      </ol>

      <form class="at-card pr-code" (ngSubmit)="askDemo()" aria-labelledby="pr-code-title">
        <h2 id="pr-code-title" class="at-card-title">{{ 'On vous a donné un code ?' | t }}</h2>
        <label class="at-form-label" for="pr-code-input">{{ 'Code de parrainage' | t }}</label>
        <div class="pr-code-row">
          <input id="pr-code-input" class="at-form-input" [(ngModel)]="code" name="code" maxlength="16" autocomplete="off"
            [placeholder]="'Exemple : ATL7K2' | t" (blur)="codeCheck.check(code)" (ngModelChange)="codeCheck.reset()"
            aria-describedby="pr-code-status" [attr.aria-invalid]="codeCheck.state() === 'unknown' ? 'true' : null"/>
          <button type="submit" class="at-btn at-btn-primary">{{ 'Demander ma démo' | t }}</button>
        </div>
        <p id="pr-code-status" class="pr-code-status" aria-live="polite">
          @if (codeCheck.state() === 'valid') {
            <span class="pr-code-ok"><span aria-hidden="true">✓</span> {{ codeValidText | t }}</span>
          } @else if (codeCheck.state() === 'unknown') {
            <span class="pr-code-ko">{{ codeUnknownText | t }}</span>
          }
        </p>
      </form>

      <aside class="pr-rules" aria-labelledby="pr-rules-title">
        <h2 id="pr-rules-title">{{ 'Les règles' | t }}</h2>
        <ul role="list">@for (r of rules; track r) { <li>{{ r | t }}</li> }</ul>
      </aside>
    </div></section>

    <section class="at-section" style="background:var(--ds-surface-2);"><div class="at-container" style="text-align:center;">
      <h2 class="at-section-title">{{ 'Vous conseillez des agences sans en être une ?' | t }}</h2>
      <p class="at-section-lead" style="margin-inline:auto;">{{ 'Notaires, cabinets et consultants peuvent rejoindre le programme partenaires.' | t }}</p>
      <div class="pr-actions">
        <a routerLink="/biz/partenaires" class="at-btn at-btn-primary at-btn-lg">{{ 'Devenir partenaire' | t }}</a>
        <a routerLink="/biz/demo" class="at-btn at-btn-secondary at-btn-lg">{{ 'Demander une démo' | t }}</a>
      </div>
    </div></section>
  `,
  styles: [`
    .pr-steps { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: var(--ds-space-5); }
    .pr-step { display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .pr-step p { margin: 0; color: var(--ds-text-muted); }
    .pr-num { display: inline-flex; align-items: center; justify-content: center; width: 36px; height: 36px; border-radius: 50%;
      background: var(--ds-marine-hl); color: var(--ds-marine); font-weight: 700; }
    .pr-rules { margin-top: var(--ds-space-8); padding: var(--ds-space-5); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .pr-rules h2 { margin: 0 0 var(--ds-space-3); font-size: var(--ds-text-lg); color: var(--ds-text); }
    .pr-rules ul { margin: 0; padding-inline-start: var(--ds-space-5); display: flex; flex-direction: column; gap: var(--ds-space-2); color: var(--ds-text); }
    .pr-code { margin-top: var(--ds-space-8); display: flex; flex-direction: column; gap: var(--ds-space-2); max-width: 560px; }
    .pr-code-row { display: flex; flex-wrap: wrap; gap: var(--ds-space-3); }
    .pr-code-row .at-form-input { flex: 1 1 200px; }
    .pr-code-status { margin: 0; min-height: 1.4em; font-size: var(--ds-text-sm); }
    .pr-code-ok { color: var(--ds-success); }
    .pr-code-ko { color: var(--ds-error); }
    .pr-actions { display: flex; flex-wrap: wrap; justify-content: center; gap: var(--ds-space-3); margin-top: var(--ds-space-5); }
  `],
})
export class ParrainageComponent {
  readonly steps = [
    { title: 'Partagez votre code', text: 'Votre code et votre lien sont dans Paramètres, rubrique Parrainage.' },
    { title: 'L’agence essaie 30 jours', text: 'Elle demande une démo avec votre code, ou ouvre votre lien : le lien reste valable 90 jours dans son navigateur.' },
    { title: 'Vous gagnez un mois', text: 'Quand l’agence a payé deux mois, ou une année, un mois offert est déduit de votre prochaine facture.' },
  ];

  readonly rules = [
    'Jusqu’à 12 mois offerts sur 12 mois.',
    'Une agence ne peut pas se recommander elle-même.',
    'Le premier lien ouvert compte.',
    'Un mois offert peut être repris si l’agence recommandée est remboursée ou ne paie plus dans les 90 jours.',
    'Le parrainage est vérifié par notre équipe avant d’être accordé.',
  ];

  private readonly router = inject(Router);
  /** Code tapé par l'agence recommandée, vérifié à la sortie du champ (EX-PAR-003). */
  code = '';
  readonly codeCheck = referralCodeCheck();
  readonly codeValidText = REFERRAL_CODE_VALID;
  readonly codeUnknownText = REFERRAL_CODE_UNKNOWN;

  /** Ouvre le formulaire de démo avec le code prérempli ; un code inconnu n'empêche rien. */
  askDemo(): void {
    const code = this.code.trim().toUpperCase();
    void this.router.navigate(['/biz/demo'], code ? { queryParams: { code } } : {});
  }

  constructor() {
    vitrinePageMeta(() => ({
      title: 'Parrainage',
      description: 'Recommandez Atlas Immobilier à une agence : un mois offert pour vous, un essai de 30 jours pour elle.',
    }));
  }
}
