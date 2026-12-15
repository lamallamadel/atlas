import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Route, Router, provideRouter } from '@angular/router';
import { PublicLayoutComponent } from './public-layout.component';
import { VITRINE_FOOTER_COLUMNS } from './public-footer.component';
import { VITRINE_SELF_SERVICE_TRIAL } from '../../pages/vitrine/shared/vitrine-trial';
import { VITRINE_ROUTES } from '../../pages/vitrine/vitrine.routes';
import { VITRINE_AR } from '../../i18n/vitrine-messages.ar';
import { PORTAL_AR } from '../../i18n/portal-messages.ar';

@Component({ template: '' })
class EmptyPage {}

/** Pages publiques de la vitrine, sans paramètre ni redirection. */
const VITRINE_PAGES = VITRINE_ROUTES
  .filter((r: Route) => !r.redirectTo && !r.path!.includes(':'))
  .map(r => '/biz' + (r.path ? '/' + r.path : ''));

describe('Pied de page de la vitrine', () => {
  async function footerAt(url: string): Promise<HTMLElement> {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      imports: [PublicLayoutComponent],
      providers: [
        provideRouter([{ path: '**', component: EmptyPage }]),
        { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: false },
      ],
    });
    await TestBed.inject(Router).navigateByUrl(url);
    const fixture = TestBed.createComponent(PublicLayoutComponent);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).querySelector('.pub-footer') as HTMLElement;
  }

  const links = (footer: HTMLElement) =>
    Array.from(footer.querySelectorAll('.pub-footer-links a')).map(a => a.getAttribute('href'));

  it('affiche le même pied de page sur toutes les pages de la vitrine, pages légales comprises', async () => {
    expect(VITRINE_PAGES).toContain('/biz/mentions-legales');
    const reference = links(await footerAt('/biz'));
    expect(reference.length).toBe(VITRINE_FOOTER_COLUMNS.reduce((n, c) => n + c.links.length, 0));
    for (const page of [...VITRINE_PAGES, '/biz/aide/premiers-pas']) {
      expect(links(await footerAt(page)), page).toEqual(reference);
    }
  });

  it('ne renvoie qu’à des pages qui existent', () => {
    const known = new Set([...VITRINE_PAGES, '/', '/pro']);
    for (const col of VITRINE_FOOTER_COLUMNS) {
      for (const link of col.links) expect(known.has(link.route), link.route).toBe(true);
    }
  });

  it('a une traduction arabe pour chaque titre et chaque lien', () => {
    const ar = { ...VITRINE_AR, ...PORTAL_AR };
    for (const col of VITRINE_FOOTER_COLUMNS) {
      expect(ar[col.title], col.title).toBeTruthy();
      for (const link of col.links) expect(ar[link.label], link.label).toBeTruthy();
    }
  });

  it('garde le pied de page du portail sur les pages du portail', async () => {
    const footer = await footerAt('/confidentialite');
    expect(footer.textContent).toContain('Rechercher');
    expect(links(footer)).toContain('/confidentialite');
    expect(links(footer)).not.toContain('/biz/confidentialite');
  });
});
