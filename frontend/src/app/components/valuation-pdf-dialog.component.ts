import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { firstValueFrom } from 'rxjs';
import {
  DsButtonComponent,
  DsDialogActionsComponent,
  DsDialogContentComponent,
  DsDialogHeaderComponent,
  DsToastService,
} from '../design-system';
import { ValuationApiService, ValuationPdfContent } from '../services/valuation-api.service';
import { ValuationPdfService } from '../services/valuation-pdf.service';
import { valuationPdfModel } from '../utils/valuation-pdf';
import { serverMessage } from './annonce-publication-panel.component';

export interface ValuationPdfDialogData {
  content: ValuationPdfContent;
}

/**
 * Aperçu de l'avis de valeur avant son téléchargement (SF-33, EX-AGT-086, 088). L'aperçu et le PDF
 * sont faits du même objet. Le fichier est fabriqué, la trace du téléchargement est gardée par le
 * serveur, puis le fichier est remis : pas de fichier sans trace. Rend `true` après un
 * téléchargement.
 */
@Component({
  selector: 'app-valuation-pdf-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DsButtonComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent],
  template: `
    <ds-dialog-header (close)="ref.close(done())">Avis de valeur en PDF</ds-dialog-header>
    <ds-dialog-content>
      <div class="ds-form-stack">
        <article class="vp-sheet" aria-label="Aperçu de l’avis de valeur">
          <header class="vp-top" [style.border-bottom-color]="m.color">
            <span class="vp-brand">
              @if (m.logo) { <img class="vp-logo" [src]="m.logo" alt=""> }
              @if (m.agencyName) { <strong>{{ m.agencyName }}</strong> }
            </span>
            <span class="vp-muted">{{ m.heading }}</span>
          </header>
          <div>
            <h3 class="vp-title">{{ m.title }}</h3>
            <p class="vp-muted">{{ m.property }}</p>
          </div>
          <!-- Un tableau défile de côté sur un écran étroit, et l'aperçu défile dans la fenêtre : le cadre prend le focus pour le clavier. -->
          <div class="vp-wrap" role="group" tabindex="0" aria-label="Fourchette de l’estimation">
            <table class="vp-table">
              <caption class="sr-only">Fourchette de l’estimation</caption>
              <thead><tr>@for (h of m.rangeHead; track h) { <th scope="col">{{ h }}</th> }</tr></thead>
              <tbody><tr>@for (c of m.rangeRow; track $index) { <td [class.vp-strong]="$index === 1">{{ c }}</td> }</tr></tbody>
            </table>
          </div>
          @if (m.pitch) { <p class="vp-pitch">{{ m.pitch }}</p> }
          <div class="vp-wrap" role="group" tabindex="0" [attr.aria-label]="m.comparablesTitle">
            <table class="vp-table">
              <caption class="vp-caption">{{ m.comparablesTitle }}</caption>
              <thead><tr>@for (h of m.comparablesHead; track h) { <th scope="col" [class.vp-num]="$index > 0">{{ h }}</th> }</tr></thead>
              <tbody>
                @for (row of m.comparablesRows; track $index) {
                  <tr>@for (c of row; track $index) { <td [class.vp-num]="$index > 0">{{ c }}</td> }</tr>
                }
              </tbody>
            </table>
          </div>
          <p class="vp-foot"><strong>{{ m.mention }}</strong> {{ m.basis }} {{ m.contact }}</p>
        </article>
        <p class="vp-hint">
          @if (m.agencyName) {
            Le PDF reprend le logo et les couleurs de {{ m.agencyName }}.
          } @else {
            Votre agence n’a pas de nom enregistré : le PDF sort sans en-tête d’agence.
          }
          Il ne cite aucun autre annonceur : ni nom, ni référence, ni lien.
        </p>
      </div>
    </ds-dialog-content>
    <ds-dialog-actions>
      <ds-button variant="ghost" (dsClick)="ref.close(done())">Fermer</ds-button>
      <ds-button variant="marine" [loading]="busy()" (dsClick)="download()">Télécharger le PDF</ds-button>
    </ds-dialog-actions>
  `,
  styles: [`
    .vp-sheet { display: flex; flex-direction: column; gap: var(--ds-space-4); padding: var(--ds-space-4); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text); font-size: var(--ds-text-sm); min-width: 0; }
    .vp-top { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--ds-space-2) var(--ds-space-3); padding-bottom: var(--ds-space-3); border-bottom: 3px solid var(--ds-marine); }
    .vp-brand { display: inline-flex; align-items: center; gap: var(--ds-space-2); min-width: 0; font-size: var(--ds-text-base); }
    .vp-logo { height: 32px; width: auto; max-width: 120px; object-fit: contain; }
    .vp-title { margin: 0 0 var(--ds-space-1); font-size: var(--ds-text-base); font-weight: 600; color: var(--ds-text); }
    .vp-muted { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .vp-wrap { overflow-x: auto; }
    .vp-wrap:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .vp-table { width: 100%; border-collapse: collapse; font-size: var(--ds-text-sm); }
    .vp-table th, .vp-table td { padding: var(--ds-space-2) var(--ds-space-3); text-align: start; border: 1px solid var(--ds-border); color: var(--ds-text); white-space: nowrap; font-variant-numeric: tabular-nums; }
    .vp-table th { font-size: var(--ds-text-xs); font-weight: 600; color: var(--ds-text-muted); background: var(--ds-surface-2); }
    .vp-table .vp-num { text-align: end; }
    .vp-strong { font-weight: 700; }
    .vp-caption { caption-side: top; text-align: start; padding-bottom: var(--ds-space-2); font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .vp-pitch { margin: 0; line-height: 1.6; color: var(--ds-text); }
    .vp-foot { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .vp-foot strong { color: var(--ds-text); }
    .vp-hint { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .sr-only { position: absolute; width: 1px; height: 1px; margin: -1px; padding: 0; overflow: hidden; clip: rect(0, 0, 0, 0); white-space: nowrap; border: 0; }
  `],
})
export class ValuationPdfDialogComponent {
  readonly ref = inject<DialogRef<boolean>>(DialogRef);
  private readonly d = inject<ValuationPdfDialogData>(DIALOG_DATA);
  private readonly api = inject(ValuationApiService);
  private readonly pdf = inject(ValuationPdfService);
  private readonly toast = inject(DsToastService);

  readonly m = valuationPdfModel(this.d.content);
  readonly busy = signal(false);
  /** Un PDF a été téléchargé depuis cette fenêtre. */
  readonly done = signal(false);

  async download(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    let doc: Awaited<ReturnType<ValuationPdfService['build']>>;
    try {
      doc = await this.pdf.build(this.m);
    } catch {
      this.busy.set(false);
      this.toast.error('Le PDF n’a pas pu être fabriqué. Réessayez.');
      return;
    }
    try {
      await firstValueFrom(this.api.recordPdf(this.d.content.valuation.id));
    } catch (err) {
      this.busy.set(false);
      this.toast.error(serverMessage(err, 'L’avis de valeur n’a pas pu être téléchargé.'));
      return;
    }
    doc.save(this.m.filename);
    this.busy.set(false);
    this.done.set(true);
    this.toast.success('Avis de valeur téléchargé.');
    this.ref.close(true);
  }
}
