import { TestBed } from '@angular/core/testing';
import { Meta } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { LEGAL_DOCS } from './legal.content';
import { splitPlaceholders } from './legal-page.component';
import { legalRoutes } from './legal.routes';
import { PORTAIL_ROUTES } from '../portail/portail.routes';
import { VITRINE_ROUTES } from '../vitrine/vitrine.routes';

describe('Pages légales (brouillons)', () => {
  /** Ouvre la page à cette adresse, avec les routes légales montées à la racine et sous /biz. */
  async function render(url: string): Promise<RouterTestingHarness> {
    TestBed.configureTestingModule({
      providers: [provideRouter([...legalRoutes(), { path: 'biz', children: legalRoutes() }])],
    });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    harness.detectChanges();
    return harness;
  }

  const otherLinks = (harness: RouterTestingHarness) =>
    Array.from(harness.routeNativeElement!.querySelectorAll('.lg-others a')).map(a => a.getAttribute('href'));

  it('déclare une route pour chaque document', () => {
    const routes = PORTAIL_ROUTES.filter(r => r.data?.['doc']).map(r => r.path);
    expect(routes.sort()).toEqual(LEGAL_DOCS.map(d => d.slug).sort());
  });

  it('déclare aussi chaque document sous /biz pour garder le pied de page de la vitrine', () => {
    const routes = VITRINE_ROUTES.filter(r => r.data?.['doc']);
    expect(routes.map(r => r.path).sort()).toEqual(LEGAL_DOCS.map(d => d.slug).sort());
  });

  it('relie les autres documents dans le même site', async () => {
    const vitrine = otherLinks(await render('/biz/cookies'));
    expect(vitrine.length).toBe(LEGAL_DOCS.length - 1);
    expect(vitrine.every(h => h!.startsWith('/biz/'))).toBe(true);
    TestBed.resetTestingModule();
    const portail = otherLinks(await render('/cookies'));
    expect(portail).toContain('/confidentialite');
    expect(portail.some(h => h!.startsWith('/biz'))).toBe(false);
  });

  it('n’invente aucun numéro ni aucune conformité', () => {
    const text = JSON.stringify(LEGAL_DOCS);
    expect(text).not.toMatch(/\d{9,}/);
    expect(text).not.toMatch(/atlasia\.app|vercite|certifié|conforme à la loi/i);
  });

  it('annonce le brouillon, surligne les inconnues et demande de ne pas indexer', async () => {
    const harness = await render('/mentions-legales');
    const el = harness.routeNativeElement!;
    expect(el.querySelector('[data-testid="legal-draft"]')).not.toBeNull();
    expect(el.querySelectorAll('mark.lg-todo').length).toBeGreaterThan(5);
    expect(TestBed.inject(Meta).getTag('name="robots"')?.content).toBe('noindex');
    harness.fixture.destroy();
    expect(TestBed.inject(Meta).getTag('name="robots"')).toBeNull();
  });

  it('découpe les inconnues entre crochets', () => {
    expect(splitPlaceholders('ICE : [à compléter].')).toEqual([
      { text: 'ICE : ', todo: false }, { text: '[à compléter]', todo: true }, { text: '.', todo: false },
    ]);
  });
});
