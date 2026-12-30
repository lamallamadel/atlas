import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { PortalI18nService } from '../../i18n/portal-i18n.service';
import { PORTAL_AR } from '../../i18n/portal-messages.ar';
import {
  VITRINE_AR, VITRINE_FRENCH_ONLY_SLUGS, VITRINE_PAGES_AR, isVitrineArabicPage,
} from '../../i18n/vitrine-messages.ar';
import { VITRINE_RESSOURCES_AR } from '../../i18n/vitrine-ressources.ar';
import { LEGAL_DOCS } from '../legal/legal.content';
import { AgencesComponent } from './agences/agences.component';
import { PromoTeursComponent } from './promoteurs/promoteurs.component';
import { FonctionsComponent } from './fonctions/fonctions.component';
import { ChangerOutilComponent } from './changer-outil/changer-outil.component';
import { SecuriteComponent } from './securite/securite.component';
import { IntegrationsComponent } from './integrations/integrations.component';
import { ROLE_PAGES } from './roles/roles';
import { CAPTURES } from './shared/captures';
import { VIDEOS } from './shared/videos';
import { NOUVEAUTES, formatNouveauteDate } from './shared/nouveautes';
import { COLLECTIONS } from './ressources/collections';
import { PortailService } from '../../services/portail.service';
import { VitrineService, publicLeadErrorMessage } from '../../services/vitrine.service';
import { VitrineHomeComponent } from './home/vitrine-home.component';
import { TarifsComponent } from './tarifs/tarifs.component';
import { DemoComponent } from './demo/demo.component';
import { ContactComponent } from './contact/contact.component';
import { MarocBandComponent } from './shared/maroc-band.component';
import { FEATURE_GROUPS } from './shared/fonctions';
import { VITRINE_SELF_SERVICE_TRIAL } from './shared/vitrine-trial';
import { ParrainageComponent } from './parrainage/parrainage.component';
import { PartenairesComponent } from './partenaires/partenaires.component';
import { ReferralApiService } from '../../services/referral-api.service';

/** Champs qui ne sont pas du texte affiché : adresses, clés, fichiers, dates, icônes. */
const NOT_TEXT = new Set([
  'key', 'slug', 'basePath', 'route', 'file', 'poster', 'captions', 'lang', 'id', 'icon', 'value',
  'date', 'capture', 'captures', 'videos', 'kind', 'ready', 'minutes',
]);

/** Tous les textes d'une donnée de la vitrine, en sautant les champs de {@link NOT_TEXT}. */
function textsOf(v: unknown, out: string[] = []): string[] {
  if (typeof v === 'string') out.push(v);
  else if (Array.isArray(v)) v.forEach(x => textsOf(x, out));
  else if (v && typeof v === 'object') {
    for (const [k, x] of Object.entries(v)) if (!NOT_TEXT.has(k)) textsOf(x, out);
  }
  return out;
}

/** Noms de portails gardés tels quels en arabe. */
const KEPT_NAMES = new Set(['Mubawab', 'Avito Immobilier']);

/** Vague 3, action 12, puis revue complète : toute la vitrine en arabe, sauf les pages légales. */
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
        { provide: ReferralApiService, useValue: {} },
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

  it('traduit toute la vitrine sauf les pages légales, avec ou sans paramètres', () => {
    expect(isVitrineArabicPage('/biz')).toBe(true);
    expect(isVitrineArabicPage('/biz/')).toBe(true);
    expect(isVitrineArabicPage('/biz/tarifs?x=1#faq')).toBe(true);
    expect(isVitrineArabicPage('/biz/demo')).toBe(true);
    expect(isVitrineArabicPage('/biz/contact')).toBe(true);
    expect(isVitrineArabicPage('/biz/fonctions')).toBe(true);
    expect(isVitrineArabicPage('/biz/pour/agent')).toBe(true);
    expect(isVitrineArabicPage('/biz/aide/agenda')).toBe(true);
    expect(isVitrineArabicPage('/biz/mentions-legales')).toBe(false);
    expect(isVitrineArabicPage('/biz/cookies?x=1')).toBe(false);
    expect(isVitrineArabicPage('/annonces')).toBe(false);
  });

  it('laisse en français exactement les pages légales et la documentation de l’API', () => {
    expect([...VITRINE_FRENCH_ONLY_SLUGS].sort()).toEqual([...LEGAL_DOCS.map(d => d.slug), 'api'].sort());
    expect(isVitrineArabicPage('/biz/api')).toBe(false);
  });

  it('ne définit pas deux fois la même clé dans les pages et les ressources', () => {
    const shared = Object.keys(VITRINE_PAGES_AR).filter(k => k in VITRINE_RESSOURCES_AR);
    expect(shared).toEqual([]);
  });

  it('a une traduction pour chaque texte des données de la vitrine', () => {
    setup();
    const create = <T>(c: Type<T>): T => TestBed.createComponent(c).componentInstance;
    const outil = create(ChangerOutilComponent);
    const texts = [
      ...textsOf([CAPTURES, VIDEOS, NOUVEAUTES, FEATURE_GROUPS, ROLE_PAGES, COLLECTIONS]),
      ...textsOf([create(AgencesComponent).features, create(PromoTeursComponent).features]),
      ...textsOf(create(FonctionsComponent).notYet),
      // Les noms de colonnes du modèle CSV restent en anglais : seule leur description se traduit.
      ...outil.columns.map(c => c.desc),
      ...textsOf([outil.sources, outil.duplicates, outil.listingFields, outil.listingRules, outil.notYet]),
      ...textsOf([create(SecuriteComponent).blocks, create(SecuriteComponent).toPublish]),
      ...textsOf([create(IntegrationsComponent).items, create(IntegrationsComponent).notYet]),
      ...textsOf([create(ParrainageComponent).steps, create(ParrainageComponent).rules]),
      ...textsOf([create(PartenairesComponent).points, create(PartenairesComponent).statuses, create(PartenairesComponent).consentText]),
    ];
    const missing = texts.filter(t => /[A-Za-zÀ-ÿ]/.test(t) && !KEPT_NAMES.has(t) && !hasArabic(t));
    expect(missing).toEqual([]);
  });

  it('date les nouveautés à la marocaine en arabe', () => {
    expect(formatNouveauteDate('2026-12-14', 'ar')).toBe('14 دجنبر 2026');
    expect(formatNouveauteDate('2026-12-14')).toBe('14 décembre 2026');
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

  it('affiche la page Tarifs en arabe, prix par utilisateur', () => {
    setup();
    const fixture = TestBed.createComponent(TarifsComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('الباقات والأسعار');
    expect(text).toContain('189');
    expect(text).toContain('94,50');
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
    expect(demo.desiredPlans().map(o => o.value)).toEqual(['', 'essentiel', 'agence', 'premium', 'reseau']);
    expect(demo.desiredPlans()[1].label).toBe('باقة Essentiel');
    expect(demo.actorTypes().find(o => o.value === 'autre')!.label).toBe('نشاط آخر');
  });

  it('reste en français quand le français est choisi', () => {
    setup('fr');
    const fixture = TestBed.createComponent(TarifsComponent);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Plans et tarifs');
    expect(text).toContain('189 MAD');
    expect(document.documentElement.getAttribute('dir')).toBe('ltr');
  });
});
