import { TestBed } from '@angular/core/testing';
import { PortalI18nService } from './portal-i18n.service';

describe('PortalI18nService', () => {
  let i18n: PortalI18nService;

  beforeEach(() => {
    localStorage.setItem('portal_lang', 'ar');
    TestBed.configureTestingModule({});
    i18n = TestBed.inject(PortalI18nService);
  });

  afterEach(() => {
    i18n.setActive(false);
    localStorage.removeItem('portal_lang');
  });

  it('translates on portal pages only, with parameters', () => {
    expect(i18n.t('Vente')).toBe('Vente');
    i18n.setActive(true);
    expect(i18n.t('Vente')).toBe('بيع');
    expect(i18n.t('Ce bien est proposé par {n} annonceurs', { n: 3 })).toBe('يعرض هذا العقار 3 معلنين');
    expect(i18n.t('Texte sans traduction')).toBe('Texte sans traduction');
    expect(document.documentElement.getAttribute('dir')).toBe('rtl');
    i18n.setActive(false);
    expect(document.documentElement.getAttribute('dir')).toBe('ltr');
    expect(document.documentElement.getAttribute('lang')).toBe('fr');
  });

  it('groups thousands with a dot in Arabic so the number stays whole right-to-left', () => {
    expect(i18n.num(15637)).toBe('15 637');
    i18n.setActive(true);
    expect(i18n.num(15637)).toBe('15.637');
    expect(i18n.num(1250000.4)).toBe('1.250.000');
  });
});
