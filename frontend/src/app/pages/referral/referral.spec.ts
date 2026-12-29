import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { NAV_GROUPS, NavContext, visibleGroups } from '../../layout/navigation';
import { settingsGroups } from '../settings/settings-shell.component';
import { ReferralSettingsComponent } from '../settings/referral-settings.component';
import { PartenairesComponent } from '../vitrine/partenaires/partenaires.component';
import { REFERRAL_ENABLED, ReferralMe } from '../../services/referral-api.service';
import { DemoComponent } from '../vitrine/demo/demo.component';
import { ParrainageComponent } from '../vitrine/parrainage/parrainage.component';
import {
  REFERRAL_STORAGE_KEY, readStoredReferral, referralFields, storeReferralFromLink,
} from '../../services/vitrine.service';
import { ReferralAdminComponent, currentQuarter } from './referral-admin.component';

const DAY = 86_400_000;
const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ');

const ME: ReferralMe = {
  code: 'ATL7K2', link: 'https://atlas.example/biz?ref=ATL7K2', canManage: true, showName: true,
  counters: { recommended: 3, clients: 1, monthsEarned: 1, monthsLeftToApply: 1 },
  capReached: false, creditCap: 12, subscriptionInactive: false, refereeTrialDays: 30,
  referees: [
    { agencyName: null, requestedAt: '2027-01-04T10:00:00', state: 'DEMANDE_RECUE', appliedAt: null },
    { agencyName: 'Agence du Port', requestedAt: '2027-01-02T10:00:00', state: 'MOIS_GAGNE', appliedAt: null },
  ],
};

describe('Parrainage (SF-14)', () => {
  afterEach(() => localStorage.removeItem(REFERRAL_STORAGE_KEY));

  describe('lien /biz?ref=CODE', () => {
    it('garde le premier code 90 jours, puis l’oublie', () => {
      const t0 = Date.UTC(2027, 0, 1);
      storeReferralFromLink('atl7k2', t0);
      storeReferralFromLink('AUTRE99', t0 + DAY);
      expect(readStoredReferral(t0 + 89 * DAY)).toEqual({ code: 'ATL7K2', at: t0 });
      expect(readStoredReferral(t0 + 91 * DAY)).toBeNull();
      expect(localStorage.getItem(REFERRAL_STORAGE_KEY)).toBeNull();
    });

    it('ignore un code mal formé', () => {
      storeReferralFromLink('<script>');
      storeReferralFromLink('ab');
      expect(readStoredReferral()).toBeNull();
    });

    it('envoie le code du lien, ou le code tapé, avec son origine', () => {
      expect(referralFields('')).toEqual({});
      expect(referralFields(' abc123 ')).toEqual({ referralCode: 'ABC123', referralFromLink: false, referralClickedAt: null });
      const at = Date.now();
      storeReferralFromLink('ATL7K2', at);
      expect(referralFields('')).toEqual({ referralCode: 'ATL7K2', referralFromLink: true, referralClickedAt: at });
      expect(referralFields('atl7k2')).toEqual({ referralCode: 'ATL7K2', referralFromLink: true, referralClickedAt: at });
      expect(referralFields('AUTRE99')).toEqual({ referralCode: 'AUTRE99', referralFromLink: false, referralClickedAt: null });
    });
  });

  describe('menus', () => {
    it('ajoute la rubrique Parrainage aux paramètres de l’agence, seulement module allumé', () => {
      const paths = (g: ReturnType<typeof settingsGroups>) => g.flatMap((x) => x.links.map((l) => l.path));
      expect(paths(settingsGroups(true, true))).not.toContain('parrainage');
      expect(paths(settingsGroups(true, false, true))).toContain('parrainage');
      expect(paths(settingsGroups(false, false, true))).not.toContain('parrainage');
    });

    it('montre le suivi des parrainages à l’équipe Atlas, seulement module allumé', () => {
      const base: NavContext = {
        agencyMember: true, manager: true, admin: true, superAdmin: true, hasCoop: false, hasB2bDemos: false, feature: () => true,
      };
      const ids = (c: NavContext) => visibleGroups(NAV_GROUPS, c).flatMap((g) => g.items.map((i) => i.id));
      expect(ids(base)).not.toContain('parrainages');
      expect(ids({ ...base, referral: true })).toContain('parrainages');
      expect(ids({ ...base, superAdmin: false, referral: true })).not.toContain('parrainages');
    });
  });

  describe('Paramètres → Parrainage', () => {
    it('affiche le code, le lien, les compteurs et les agences recommandées', () => {
      TestBed.configureTestingModule({ imports: [ReferralSettingsComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(ReferralSettingsComponent);
      fixture.detectChanges();
      http.expectOne('/api/v1/referral/me').flush(ME);
      fixture.detectChanges();
      const el = fixture.nativeElement as HTMLElement;
      expect(text(el)).toContain('ATL7K2');
      expect(text(el)).toContain('https://atlas.example/biz?ref=ATL7K2');
      expect(text(el)).toContain('Agence en cours de création');
      expect(text(el)).toContain('Mois gagné');
      expect(text(el)).toContain('Changer de code');
      http.verify();
    });

    it('ne propose pas de changer de code à un manager', () => {
      TestBed.configureTestingModule({ imports: [ReferralSettingsComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(ReferralSettingsComponent);
      fixture.detectChanges();
      http.expectOne('/api/v1/referral/me').flush({ ...ME, canManage: false });
      fixture.detectChanges();
      expect(text(fixture.nativeElement)).not.toContain('Changer de code');
    });
  });

  describe('Vitrine → Partenaires', () => {
    function create() {
      TestBed.configureTestingModule({
        imports: [PartenairesComponent],
        providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
      });
      const fixture = TestBed.createComponent(PartenairesComponent);
      fixture.detectChanges();
      return { fixture, http: TestBed.inject(HttpTestingController) };
    }

    it('exige l’ICE d’une société et le consentement', () => {
      const { fixture } = create();
      const cmp = fixture.componentInstance;
      Object.assign(cmp.form, {
        companyName: 'Cabinet Nour', legalStatus: 'SOCIETE', contactName: 'Nour Idrissi', email: 'nour@cabinet.ma', phone: '0661000000',
      });
      expect(cmp.isValid()).toBe(false);
      cmp.form.ice = '123';
      cmp.form.consent = true;
      expect(cmp.isValid()).toBe(false);
      cmp.form.consent = false;
      cmp.form.ice = '001234567000089';
      expect(cmp.isValid()).toBe(false);
      cmp.form.consent = true;
      expect(cmp.isValid()).toBe(true);
    });

    it('envoie la candidature et dit au particulier que le programme ne lui est pas ouvert', () => {
      const { fixture, http } = create();
      const cmp = fixture.componentInstance;
      Object.assign(cmp.form, {
        companyName: 'Nour Idrissi', legalStatus: 'PARTICULIER', ice: '123', contactName: 'Nour Idrissi',
        email: 'nour@mail.ma', phone: '0661000000', consent: true,
      });
      cmp.submit();
      const req = http.expectOne('/api/v1/portal/referral/partner-applications');
      expect(req.request.body.ice).toBe('');
      req.flush({ status: 'REFUSE' });
      fixture.detectChanges();
      expect(text(fixture.nativeElement)).toContain('réservé aux professionnels');
    });
  });

  describe('Vitrine → code tapé (EX-PAR-003)', () => {
    function create<T>(component: Type<T>) {
      TestBed.configureTestingModule({
        imports: [component],
        providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), { provide: REFERRAL_ENABLED, useValue: true }],
      });
      const fixture = TestBed.createComponent(component);
      fixture.detectChanges();
      return { fixture, http: TestBed.inject(HttpTestingController) };
    }

    function blur(fixture: { nativeElement: HTMLElement }, id: string, value: string) {
      const input = fixture.nativeElement.querySelector(`#${id}`) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    }

    it('dit sur la démo qu’un code est reconnu, sans jamais demander le nom du parrain', async () => {
      const { fixture, http } = create(DemoComponent);
      await fixture.whenStable();
      blur(fixture, 'd-ref', ' atl7k2 ');
      const req = http.expectOne('/api/v1/portal/referral/codes/ATL7K2');
      req.flush({ valide: true, type: 'CLIENT' });
      fixture.detectChanges();
      expect(text(fixture.nativeElement)).toContain('Code reconnu : vous aurez 30 jours d’essai.');
      // La même valeur ne repart pas au serveur.
      (fixture.nativeElement.querySelector('#d-ref') as HTMLInputElement).dispatchEvent(new Event('blur'));
      http.expectNone('/api/v1/portal/referral/codes/ATL7K2');
    });

    it('dit sur la démo qu’un code n’existe pas, et la demande reste possible', async () => {
      const { fixture, http } = create(DemoComponent);
      await fixture.whenStable();
      blur(fixture, 'd-ref', 'ZZZZZZ');
      http.expectOne('/api/v1/portal/referral/codes/ZZZZZZ').flush(null, { status: 404, statusText: 'Not Found' });
      fixture.detectChanges();
      expect(text(fixture.nativeElement)).toContain('Ce code n’existe pas. Vérifiez-le auprès de la personne qui vous l’a donné.');
      expect(fixture.nativeElement.querySelector('#d-ref').getAttribute('aria-invalid')).toBe('true');
      const cmp = fixture.componentInstance;
      Object.assign(cmp.form, { nom: 'Agence Nour', email: 'nour@agence.ma', tel: '0661000000', actorType: 'agence', consent: true });
      expect(cmp.isValid()).toBe(true);
    });

    it('ne dit rien quand le serveur ne répond pas', async () => {
      const { fixture, http } = create(DemoComponent);
      await fixture.whenStable();
      blur(fixture, 'd-ref', 'ATL7K2');
      http.expectOne('/api/v1/portal/referral/codes/ATL7K2').flush(null, { status: 500, statusText: 'Error' });
      fixture.detectChanges();
      expect(text(fixture.nativeElement)).not.toContain('Ce code n’existe pas');
      expect(text(fixture.nativeElement)).not.toContain('Code reconnu');
    });

    it('vérifie le code sur la page Parrainage et ouvre la démo avec ce code', async () => {
      const { fixture, http } = create(ParrainageComponent);
      await fixture.whenStable();
      blur(fixture, 'pr-code-input', 'abc234');
      http.expectOne('/api/v1/portal/referral/codes/ABC234').flush({ valide: true, type: 'PARTENAIRE' });
      fixture.detectChanges();
      expect(text(fixture.nativeElement)).toContain('Code reconnu');
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      fixture.componentInstance.askDemo();
      expect(navigate).toHaveBeenCalledWith(['/biz/demo'], { queryParams: { code: 'ABC234' } });
    });
  });

  describe('Plateforme → Parrainages', () => {
    it('donne le trimestre en cours au format 2027-T1', () => {
      expect(currentQuarter(new Date(2027, 0, 15))).toBe('2027-T1');
      expect(currentQuarter(new Date(2027, 11, 31))).toBe('2027-T4');
    });

    it('valide un parrainage qualifié', () => {
      TestBed.configureTestingModule({ imports: [ReferralAdminComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(ReferralAdminComponent);
      fixture.detectChanges();
      const row = {
        id: 7, partnerId: 1, partnerName: 'Agence du Port', partnerType: 'CLIENT', source: 'LIEN', status: 'QUALIFIEE', reason: null,
        signals: ['DEMO_ANTERIEURE'], dossierId: 12, leadName: 'Karim', leadEmail: 'k@a.ma', leadPhone: null, referredOrgId: 'org-2',
        referredOrgName: 'Agence Nord', firstClickAt: null, paidMonths: 2, annualPaidAt: null, qualifiedAt: '2027-03-01T00:00:00',
        validatedBy: null, validatedAt: null, proof: null, createdAt: '2027-01-01T00:00:00', rewardId: null, rewardStatus: null,
      };
      http.expectOne('/api/v1/admin/referral/attributions').flush([row]);
      http.expectOne('/api/v1/admin/referral/partners').flush([]);
      fixture.detectChanges();
      const el = fixture.nativeElement as HTMLElement;
      expect(text(el)).toContain('Agence Nord');
      expect(text(el)).toContain('Demande de démo antérieure au parrainage');
      fixture.componentInstance.validate(row as never);
      http.expectOne('/api/v1/admin/referral/attributions/7/validate')
        .flush({ ...row, rewardId: 3, rewardStatus: 'ACQUISE' });
      fixture.detectChanges();
      expect(text(el)).toContain('Récompense : Acquise');
      http.verify();
    });
  });
});
