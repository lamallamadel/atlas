import { TestBed } from '@angular/core/testing';
import { Meta } from '@angular/platform-browser';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { LEGAL_DOCS } from './legal.content';
import { LegalPageComponent, splitPlaceholders } from './legal-page.component';
import { PORTAIL_ROUTES } from '../portail/portail.routes';
import { VITRINE_ROUTES } from '../vitrine/vitrine.routes';

describe('Pages légales (brouillons)', () => {
  function render(doc: string, base?: string) {
    TestBed.configureTestingModule({
      imports: [LegalPageComponent],
      providers: [provideRouter([]), { provide: ActivatedRoute, useValue: { snapshot: { data: { doc, base } } } }],
    });
    const fixture = TestBed.createComponent(LegalPageComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('déclare une route pour chaque document', () => {
    const routes = PORTAIL_ROUTES.filter(r => r.data?.['doc']).map(r => r.path);
    expect(routes.sort()).toEqual(LEGAL_DOCS.map(d => d.slug).sort());
  });

  it('déclare aussi chaque document sous /biz pour garder le pied de page de la vitrine', () => {
    const routes = VITRINE_ROUTES.filter(r => r.data?.['doc']);
    expect(routes.map(r => r.path).sort()).toEqual(LEGAL_DOCS.map(d => d.slug).sort());
    expect(routes.every(r => r.data!['base'] === '/biz')).toBe(true);
  });

  it('relie les autres documents dans le même site', () => {
    const fixture = render('cookies', '/biz');
    const hrefs = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.lg-others a')).map(a => a.getAttribute('href'));
    expect(hrefs.length).toBe(LEGAL_DOCS.length - 1);
    expect(hrefs.every(h => h!.startsWith('/biz/'))).toBe(true);
  });

  it('n’invente aucun numéro ni aucune conformité', () => {
    const text = JSON.stringify(LEGAL_DOCS);
    expect(text).not.toMatch(/\d{9,}/);
    expect(text).not.toMatch(/atlasia\.app|vercite|certifié|conforme à la loi/i);
  });

  it('annonce le brouillon, surligne les inconnues et demande de ne pas indexer', () => {
    const fixture = render('mentions-legales');
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('[data-testid="legal-draft"]')).not.toBeNull();
    expect(el.querySelectorAll('mark.lg-todo').length).toBeGreaterThan(5);
    expect(TestBed.inject(Meta).getTag('name="robots"')?.content).toBe('noindex');
    fixture.destroy();
    expect(TestBed.inject(Meta).getTag('name="robots"')).toBeNull();
  });

  it('découpe les inconnues entre crochets', () => {
    expect(splitPlaceholders('ICE : [à compléter].')).toEqual([
      { text: 'ICE : ', todo: false }, { text: '[à compléter]', todo: true }, { text: '.', todo: false },
    ]);
  });
});
