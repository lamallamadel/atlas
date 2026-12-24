import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Type } from '@angular/core';
import { NOUVEAUTES, formatNouveauteDate } from './shared/nouveautes';
import { NouveautesComponent } from './nouveautes/nouveautes.component';
import { IntegrationsComponent } from './integrations/integrations.component';
import { VITRINE_ROUTES } from './vitrine.routes';

/** Promesses que la vitrine ne doit jamais faire tant qu'elles ne sont pas vraies. */
const OVERCLAIMS = /certifi|ISO ?27001|RGPD|h[ée]berg[ée]e? au Maroc|garanti|chiffr[ée]e?s? de bout en bout|99[.,]9|synchronis|Zapier|Salesforce|HubSpot|Facebook Ads/i;

function render<T>(component: Type<T>) {
  TestBed.configureTestingModule({ imports: [component], providers: [provideRouter([])] });
  const fixture = TestBed.createComponent(component);
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('Vitrine — vague 3 : Nouveautés et Intégrations', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('déclare les deux pages dans les routes /biz', () => {
    const paths = VITRINE_ROUTES.map(r => r.path);
    expect(paths).toContain('nouveautes');
    expect(paths).toContain('integrations');
  });

  it('tient un journal daté, du plus récent au plus ancien', () => {
    const dates = NOUVEAUTES.map(n => n.date);
    for (const d of dates) expect(d).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect([...dates].sort().reverse()).toEqual(dates);
    expect(formatNouveauteDate('2026-12-14')).toBe('14 décembre 2026');
  });

  it('affiche chaque nouveauté avec sa date lisible et son lien d’aide', () => {
    const el = render(NouveautesComponent);
    const entries = el.querySelectorAll('.nv-entry');
    expect(entries.length).toBe(NOUVEAUTES.length);
    expect(entries[0].querySelector('time')?.getAttribute('datetime')).toBe(NOUVEAUTES[0].date);
    const text = el.textContent ?? '';
    expect(text).toContain('14 décembre 2026');
    // Le mandat en ligne attend la validation juridique : la page le dit.
    expect(text).toContain('validé par un juriste');
    for (const n of NOUVEAUTES) {
      if (n.link) expect(el.querySelector(`a[href="${n.link.route}"]`), n.link.route).not.toBeNull();
    }
    expect(text).not.toMatch(OVERCLAIMS);
  });

  it('ne présente que les intégrations du code, et dit ce qui manque', () => {
    const el = render(IntegrationsComponent);
    const titles = [...el.querySelectorAll('.ig-card h2')].map(h => h.textContent?.trim());
    expect(titles).toEqual([
      'WhatsApp Business', 'Mubawab', 'Avito Immobilier',
      'Google Agenda, Outlook, Apple Calendrier', 'Twilio', 'API et webhooks', 'Excel et CSV',
    ]);
    const text = el.textContent ?? '';
    expect(text).toContain('Pas encore disponible');
    expect(text).toContain('Paramètres → Accès API');
    expect(el.querySelector('a[href="/biz/api"]')).not.toBeNull();
    expect(el.querySelector('a[href="/biz/aide/diffuser-mubawab-avito"]')).not.toBeNull();
    expect(text).not.toMatch(OVERCLAIMS);
  });
});
