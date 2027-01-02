import { Component, input, output, inject, signal, DestroyRef } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AnnonceApiService, AnnonceResponse } from '../services/annonce-api.service';
import { DsButtonComponent, DsCardComponent } from '../design-system';
import { WriteActionDirective } from '../directives/write-action.directive';

@Component({
  selector: 'app-listing-copy', standalone: true, imports: [DsButtonComponent, DsCardComponent, WriteActionDirective],
  template: `
    <ds-card>
      <h2>Textes par portail</h2>
      <p>Choisissez le style de publication. Appliquer remplace le titre et la description de l’annonce pour tous ses canaux.</p>
      <div class="controls">
        <label>Portail <select #platform [disabled]="busy()" (change)="reset()"><option value="MUBAWAB">Mubawab</option><option value="AVITO">Avito</option></select></label>
        <label>Langue <select #lang [disabled]="busy()" (change)="reset()"><option value="fr">Français</option><option value="ar">Arabe</option></select></label>
        <ds-button appWriteAction [loading]="busy()" (dsClick)="suggest(platform.value, lang.value)">Proposer un texte</ds-button>
      </div>
      @if (error()) { <p role="alert">{{ error() }}</p> }
      <div class="compare">
        <section><h3>Original</h3><strong dir="auto">{{ listing().title }}</strong><p dir="auto">{{ listing().description }}</p></section>
        @if (draft(); as d) {
          @if (d.id === listing().id) {
            <section class="draft"><h3>Proposition · {{ platform.value }}</h3>
              <div [attr.lang]="lang.value" [attr.dir]="lang.value === 'ar' ? 'rtl' : 'ltr'"><strong>{{ d.title }}</strong><p>{{ d.description }}</p></div>
              <ds-button appWriteAction [loading]="busy()" (dsClick)="apply()">Appliquer</ds-button>
              <ds-button variant="ghost" [disabled]="busy()" (dsClick)="reset()">Écarter</ds-button>
            </section>
          }
        }
      </div>
    </ds-card>`,
  styles: [`
    .controls,.compare {display:flex;flex-wrap:wrap;align-items:center;gap:var(--ds-space-4);}
    select {font:inherit;padding:var(--ds-space-2);color:inherit;background:var(--ds-surface);}
    .compare {align-items:stretch;margin-top:var(--ds-space-4);}
    section {flex:1 1 17rem;min-width:0;overflow-wrap:anywhere;padding:var(--ds-space-4);}
    .draft {border-inline-start:3px solid var(--ds-copper);}
  `],
})
export class ListingCopyComponent {
  readonly listing = input.required<AnnonceResponse>();
  readonly applied = output<void>();
  readonly draft = signal<{id:number; title:string; description:string} | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  private readonly api = inject(AnnonceApiService);
  private readonly destroy = inject(DestroyRef);
  reset(): void { this.draft.set(null); this.error.set(''); }
  suggest(portal:string, language:string): void {
    if (this.busy()) return;
    const id = this.listing().id;
    this.reset();
    this.busy.set(true);
    this.api.portalText(id, portal, language).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: value => { this.busy.set(false); this.draft.set({ ...value, id }); },
      error: e => {
        this.busy.set(false);
        this.error.set(String(e?.error?.detail ?? '').includes('COPY_NUMBERS')
          ? 'Proposition écartée : elle citait un chiffre absent de l’annonce. Relancez la proposition.'
          : 'Proposition indisponible. Vérifiez l’IA de diffusion, l’annexe et le quota.');
      },
    });
  }
  apply(): void {
    const d = this.draft();
    if (!d || d.id !== this.listing().id || this.busy()) return;
    this.busy.set(true);
    this.api.update(d.id, { title: d.title, description: d.description }).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: () => { this.busy.set(false); this.reset(); this.applied.emit(); },
      error: () => { this.busy.set(false); this.error.set('L’annonce n’a pas pu être modifiée.'); },
    });
  }
}
