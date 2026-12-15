import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PortalI18nService } from '../../i18n/portal-i18n.service';
import { PORTAL_AR } from '../../i18n/portal-messages.ar';
import { VITRINE_AR, isVitrineArabicPage } from '../../i18n/vitrine-messages.ar';
import { PortailService } from '../../services/portail.service';
import { VitrineService, publicLeadErrorMessage } from '../../services/vitrine.service';
import { VitrineHomeComponent } from './home/vitrine-home.component';
import { TarifsComponent } from './tarifs/tarifs.component';
import { DemoComponent } from './demo/demo.component';
import { ContactComponent } from './contact/contact.component';
import { MarocBandComponent } from './shared/maroc-band.component';
import { FEATURE_GROUPS } from './shared/fonctions';
import { VITRINE_SELF_SERVICE_TRIAL } from './shared/vitrine-trial';

/** Vague 3, action 12 : accueil, tarifs, démo et contact de la vitrine en arabe. */
describe('Vitrine en arabe', () => {
  const hasArabic = (fr: string) => fr in VITRINE_AR || fr in PORTAL_AR;

  function setup(lang: 'ar' | 'fr' = 'ar') {
    localStorage.setItem('portal_lang', lang);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: false },
        { provide: PortailService, useValue: { getOverview: () => of({ listings: 12450, verifiedAgencies: 0 }) } },
        { provide: VitrineService, useValue: {} },
      ],
    });
    const i18n = TestBed.inject(PortalI18nService);
    i18n.setActive(true);
    return i18n;
  }

  afterEach(() => {
    TestBed.inject(PortalI18nService).setActive(false);
    localStorage.removeItem('portal_lang');
  });

  it('ne traduit que les pages listées, avec ou sans paramètres', () => {
    expect(isVitrineArabicPage('/biz')).toBe(true);
    expect(isVitrineArabicPage('/biz/')).toBe(true);
    expect(isVitrineArabicPage('/biz/tarifs?x=1#faq')).toBe(true);
    expect(isVitrineArabicPage('/biz/demo')).toBe(true);
    expect(isVitrineArabicPage('/biz/contact')).toBe(true);
    expect(isVitrineArabicPage('/biz/mentions-legales')).toBe(true);
    expect(isVitrineArabicPage('/biz/cookies')).toBe(true);
    expect(isVitrineArabicPage('/biz/fonctions')).toBe(false);
    expect(isVitrineArabicPage('/biz/aide/agenda')).toBe(false);
  });

  it('ne redéfinit aucune clé du portail', () => {
    const shared = Object.keys(VITRINE_AR).filter(k => k in PORTAL_AR);
    expect(shared).toEqual([]);
  });

  it('a une traduction pour chaque texte tiré du code (cartes, FAQ, options, erreurs)', () => {
    setup();
    const tarifs = TestBed.createComponent(TarifsComponent).componentInstance;
    const home = TestBed.createComponent(VitrineHomeComponent).componentInstance;
    const band = TestBed.createComponent(MarocBandComponent).componentInstance;
    const demo = TestBed.createComponent(DemoComponent).componentInstance;
    const contact = TestBed.createComponent(ContactComponent).componentInstance;
    const texts = [
      ...tarifs.plans.flatMap(p => [p.note, ...p.features]),
      ...tarifs.limits.flatMap(l => [l.label, ...l.values.filter(v => /\D/.test(v))]),
      ...tarifs.addons.flatMap(a => [a.label, a.price]),
      ...tarifs.faqs.flatMap(f => [f.q, f.a, ...(f.link ? [f.link.label] : [])]),
      ...FEATURE_GROUPS.flatMap(g => [g.title, ...g.rows]),
      ...home.features.flatMap(f => [f.title, f.desc]),
      ...home.roles.map(r => r.label),
      'Annonces publiées', 'Agences vérifiées',
      ...band.items.flatMap(i => [i.title, i.desc]),
      ...demo.needOptions,
      ...[demo.villes(), demo.actorTypes(), demo.teamSizes(), demo.desiredPlans(), contact.sujetOptions()]
        .flatMap(opts => opts.map(o => o.label)),
      demo.consentText,
      ...['CONSENT_REQUIRED', 'CONTACT_REQUIRED', 'ANNONCE_NOT_FOUND', 'AUTRE']
        .map(d => publicLeadErrorMessage({ error: { detail: d } })),
    ];
    // Les options de ville déjà traduites par le portail sont lues ici en arabe.
    const missing = texts.filter(t => !/[؀-ۿ]/.test(t) && !hasArabic(t));
    expect(missing).toEqual([]);
  });

  it('affiche la page Tarifs en arabe, prix groupés par un point', () => {
    setup();
    const fixture = TestBed.createComponent(TarifsComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('الباقات والأسعار');
    expect(text).toContain('1.290');
    expect(text).toContain('درهم');
    expect(text).toContain('Essentiel');
    expect(text).not.toContain('Plans et tarifs');
    expect(document.documentElement.getAttribute('dir')).toBe('rtl');
  });

  it('affiche l’accueil et le bandeau Maroc en arabe', () => {
    setup();
    const fixture = TestBed.createComponent(VitrineHomeComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('نظام إدارة العملاء للوكالات العقارية في المغرب');
    expect(text).toContain('مصمَّم للمغرب');
    expect(text).toContain('لا عميل محتمل منسي');
    expect(text).not.toContain('Aucun lead oublié');
  });

  it('garde les valeurs envoyées quand les libellés du formulaire de démo sont en arabe', () => {
    setup();
    const demo = TestBed.createComponent(DemoComponent).componentInstance;
    expect(demo.desiredPlans().map(o => o.value)).toEqual(['', 'essentiel', 'agence', 'reseau']);
    expect(demo.desiredPlans()[1].label).toBe('باقة Essentiel');
    expect(demo.actorTypes().find(o => o.value === 'autre')!.label).toBe('نشاط آخر');
  });

  it('reste en français quand le français est choisi', () => {
    setup('fr');
    const fixture = TestBed.createComponent(TarifsComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Plans et tarifs');
    expect(text).toContain('1\u00a0290');
    expect(document.documentElement.getAttribute('dir')).toBe('ltr');
  });
});
