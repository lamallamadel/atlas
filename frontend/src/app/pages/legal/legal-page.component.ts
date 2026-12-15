import { ChangeDetectionStrategy, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { Meta, Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { LEGAL_DOCS, LegalDoc } from './legal.content';

/** Morceau de texte : texte normal, ou inconnue `[à compléter]` affichée surlignée. */
export interface TextPart { text: string; todo: boolean }

export function splitPlaceholders(text: string): TextPart[] {
  return text.split(/(\[[^\]]+\])/).filter(s => s !== '').map(s => ({ text: s, todo: /^\[[^\]]+\]$/.test(s) }));
}

/**
 * Page légale (mentions, confidentialité, conditions, cookies). Tant qu'un document est en
 * brouillon, la page l'annonce en tête et demande aux moteurs de ne pas l'indexer.
 */
@Component({
  selector: 'app-legal-page',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  styleUrls: ['./legal-page.component.scss'],
  template: `
    <div class="at-container lg-wrap">
      <article class="lg-article">
        <h1 class="lg-title">{{ doc.title }}</h1>
        <p class="lg-meta">Version du {{ doc.updated }}</p>

        @if (doc.draft) {
          <div class="lg-draft" role="note" data-testid="legal-draft">
            <strong>Document en cours de rédaction</strong>
            Ce texte est un brouillon : il n’a pas encore de valeur contractuelle. Les passages
            <mark class="lg-todo">surlignés</mark> seront complétés avant la mise en service.
          </div>
        }

        @for (b of doc.blocks; track $index) {
          @switch (b.kind) {
            @case ('h2') { <h2>{{ b.text }}</h2> }
            @case ('p') { <p>@for (t of parts(b.text); track $index) { @if (t.todo) { <mark class="lg-todo">{{ t.text }}</mark> } @else { {{ t.text }} } }</p> }
            @case ('ul') {
              <ul>@for (i of b.items; track $index) { <li>@for (t of parts(i); track $index) { @if (t.todo) { <mark class="lg-todo">{{ t.text }}</mark> } @else { {{ t.text }} } }</li> }</ul>
            }
            @case ('ol') {
              <ol>@for (i of b.items; track $index) { <li>@for (t of parts(i); track $index) { @if (t.todo) { <mark class="lg-todo">{{ t.text }}</mark> } @else { {{ t.text }} } }</li> }</ol>
            }
            @case ('tip') { <p>{{ b.text }}</p> }
          }
        }

        <nav class="lg-others" aria-label="Autres documents légaux">
          @for (o of others; track o.slug) {
            <a [routerLink]="base + '/' + o.slug">{{ o.title }}</a>
          }
        </nav>
      </article>
    </div>
  `,
})
export class LegalPageComponent implements OnInit, OnDestroy {
  private readonly route = inject(ActivatedRoute);
  private readonly title = inject(Title);
  private readonly meta = inject(Meta);

  readonly doc: LegalDoc = LEGAL_DOCS.find(d => d.slug === this.route.snapshot.data['doc']) ?? LEGAL_DOCS[0];
  readonly others: LegalDoc[] = LEGAL_DOCS.filter(d => d.slug !== this.doc.slug);
  /** Préfixe des liens vers les autres documents : '' (portail) ou '/biz' (vitrine). */
  readonly base: string = this.route.snapshot.data['base'] ?? '';

  parts(text: string): TextPart[] { return splitPlaceholders(text); }

  ngOnInit(): void {
    this.title.setTitle(`${this.doc.title} — Atlas Immobilier`);
    this.meta.updateTag({ name: 'description', content: this.doc.summary });
    if (this.doc.draft) this.meta.updateTag({ name: 'robots', content: 'noindex' });
  }

  ngOnDestroy(): void {
    if (this.doc.draft) this.meta.removeTag('name="robots"');
  }
}
