import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { COLLECTIONS } from './collections';
import { RessourceArticleComponent } from './ressource-article.component';
import { RessourceHubComponent } from './ressource-hub.component';
import { articlesOf } from './ressources.model';
import { VITRINE_ROUTES } from '../vitrine.routes';

function routeStub(collection: string, slug?: string) {
  const paramMap = convertToParamMap(slug ? { slug } : {});
  return { snapshot: { data: { collection }, paramMap }, paramMap: of(paramMap) };
}

describe('Vitrine — ressources', () => {
  function render<T>(cmp: Type<T>, collection: string, slug?: string) {
    TestBed.configureTestingModule({
      imports: [cmp],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: routeStub(collection, slug) }],
    });
    const fixture = TestBed.createComponent(cmp);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('a des adresses uniques et un contenu dans chaque article', () => {
    for (const c of Object.values(COLLECTIONS)) {
      const all = articlesOf(c);
      expect(all.length).toBeGreaterThan(3);
      expect(new Set(all.map(a => a.slug)).size).toBe(all.length);
      for (const a of all) {
        expect(a.slug).toMatch(/^[a-z0-9-]+$/);
        expect(a.blocks.length).toBeGreaterThan(1);
        expect(a.summary.length).toBeLessThan(170);
      }
    }
  });

  it('déclare une route pour chaque collection et ses articles', () => {
    const paths = VITRINE_ROUTES.map(r => r.path);
    for (const key of Object.keys(COLLECTIONS)) {
      expect(paths).toContain(key);
      expect(paths).toContain(`${key}/:slug`);
    }
  });

  it('ne promet pas ce que l’outil ne fait pas', () => {
    const text = JSON.stringify(COLLECTIONS);
    expect(text).not.toMatch(/en un clic|illimité|garanti|certifié|conforme à la loi/i);
  });

  it('liste les articles du centre d’aide', () => {
    const el = render(RessourceHubComponent, 'aide');
    expect(el.querySelector('h1')!.textContent).toContain('Comment pouvons-nous vous aider');
    expect(el.querySelectorAll('.rs-card').length).toBe(articlesOf(COLLECTIONS.aide).length);
  });

  it('affiche un article avec ses voisins', () => {
    const el = render(RessourceArticleComponent, 'cours-crm', 'qualifier-un-lead');
    expect(el.querySelector('h1')!.textContent).toContain('Qualifier un lead');
    expect(el.querySelectorAll('.rs-pager-link').length).toBe(2);
  });

  it('dit qu’une adresse inconnue est introuvable', () => {
    const el = render(RessourceArticleComponent, 'formation', 'nexiste-pas');
    expect(el.querySelector('[data-testid="not-found"]')).not.toBeNull();
  });
});
