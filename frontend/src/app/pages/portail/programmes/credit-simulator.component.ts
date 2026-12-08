import { ChangeDetectionStrategy, Component, computed, input, signal, effect } from '@angular/core';
import { TranslatePipe } from '../../../i18n/t.pipe';
import { monthlyPayment } from '../../../services/portal-program-api.service';

export function madAmount(n: number): string {
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(Math.round(n)) + ' MAD';
}

function parse(v: string): number {
  const n = Number(String(v).replace(/\s/g, '').replace(',', '.'));
  return Number.isFinite(n) ? n : NaN;
}

/**
 * Simulateur de crédit immobilier : prix, apport, taux annuel et durée donnent le montant emprunté,
 * la mensualité et le coût des intérêts. Indicatif : hors assurance, frais de dossier et frais
 * d'acquisition ; le taux est celui que le visiteur saisit (celui de sa banque).
 */
@Component({
  selector: 'app-credit-simulator',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe],
  template: `
    <section class="cs" aria-labelledby="cs-title">
      <h2 id="cs-title" class="cs-h2">{{ 'Simulateur de crédit' | t }}</h2>
      <div class="cs-grid">
        <div class="at-form-group">
          <label class="at-form-label" for="cs-price">{{ 'Prix du bien (MAD)' | t }}</label>
          <input id="cs-price" class="at-form-input" inputmode="numeric" [value]="priceText()" (input)="priceText.set(val($event))" />
        </div>
        <div class="at-form-group">
          <label class="at-form-label" for="cs-down">{{ 'Apport personnel (MAD)' | t }}</label>
          <input id="cs-down" class="at-form-input" inputmode="numeric" [value]="downText()" (input)="downText.set(val($event))" />
        </div>
        <div class="at-form-group">
          <label class="at-form-label" for="cs-rate">{{ 'Taux annuel (%)' | t }}</label>
          <input id="cs-rate" class="at-form-input" inputmode="decimal" aria-describedby="cs-rate-hint" [value]="rateText()" (input)="rateText.set(val($event))" />
          <span id="cs-rate-hint" class="cs-hint">{{ 'Saisissez le taux proposé par votre banque.' | t }}</span>
        </div>
        <div class="at-form-group">
          <label class="at-form-label" for="cs-years">{{ 'Durée (années)' | t }}</label>
          <input id="cs-years" class="at-form-input" inputmode="numeric" [value]="yearsText()" (input)="yearsText.set(val($event))" />
        </div>
      </div>
      @if (result(); as r) {
        <dl class="cs-result" aria-live="polite">
          <div><dt>{{ 'Montant emprunté' | t }}</dt><dd><bdi>{{ amount(r.borrowed) }}</bdi></dd></div>
          <div class="cs-main"><dt>{{ 'Mensualité' | t }}</dt><dd><bdi>{{ amount(r.monthly) }}</bdi></dd></div>
          <div><dt>{{ 'Coût des intérêts' | t }}</dt><dd><bdi>{{ amount(r.interest) }}</bdi></dd></div>
        </dl>
      } @else {
        <p class="cs-hint" aria-live="polite">{{ "Indiquez un prix supérieur à l'apport, un taux et une durée." | t }}</p>
      }
      <p class="cs-hint">{{ "Simulation indicative, hors assurance, frais de dossier et frais d'acquisition. Seule votre banque peut vous faire une offre de prêt." | t }}</p>
    </section>
  `,
  styles: [`
    .cs { padding: var(--ds-space-6); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-xl); background: var(--ds-surface); display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .cs-h2 { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-xl); color: var(--ds-text); }
    .cs-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: var(--ds-space-4); }
    .cs-hint { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cs-result { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--ds-space-4); margin: 0; }
    .cs-result div { padding: var(--ds-space-4); border-radius: var(--ds-radius-lg); background: var(--ds-surface-offset); }
    .cs-result dt { font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cs-result dd { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-lg); font-weight: 700; color: var(--ds-text); }
    .cs-main dd { color: var(--ds-marine); font-size: var(--ds-text-xl); }
  `],
})
export class CreditSimulatorComponent {
  /** Prix proposé (lot choisi) ; le visiteur peut le changer. */
  readonly price = input<number | null>(null);

  readonly priceText = signal('');
  readonly downText = signal('');
  readonly rateText = signal('');
  readonly yearsText = signal('20');
  readonly amount = madAmount;

  constructor() {
    effect(() => {
      const p = this.price();
      if (p && p > 0) {
        this.priceText.set(String(Math.round(p)));
      }
    });
  }

  readonly result = computed(() => {
    const price = parse(this.priceText());
    const down = this.downText().trim() ? parse(this.downText()) : 0;
    const rate = parse(this.rateText());
    const years = parse(this.yearsText());
    if (!(price > 0) || !(down >= 0) || !(rate >= 0) || !this.rateText().trim() || !(years > 0 && years <= 30)) return null;
    const borrowed = price - down;
    if (!(borrowed > 0)) return null;
    const monthly = monthlyPayment(borrowed, rate, years);
    return { borrowed, monthly, interest: monthly * Math.round(years * 12) - borrowed };
  });

  val(e: Event): string { return (e.target as HTMLInputElement).value; }
}
