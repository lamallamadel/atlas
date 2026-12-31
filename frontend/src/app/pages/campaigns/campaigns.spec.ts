import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { DsChoiceCardsComponent, DsFactDirective, DsFactListComponent, DsGaugeComponent } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import { AuthService } from '../../services/auth.service';
import { Campaign, CampaignSummary } from '../../services/people-api.service';
import { campaignDates, campaignFigures, initials, statusBadge } from '../../utils/people-view';
import { CampaignChannelsComponent } from './campaign-channels.component';
import { CampaignContactsComponent } from './campaign-contacts.component';
import { CampaignCreateComponent } from './campaign-create.component';
import { CampaignDetailComponent } from './campaign-detail.component';
import { CampaignLeadsComponent } from './campaign-leads.component';
import { CampaignMessageComponent } from './campaign-message.component';
import { CampaignSettingsComponent } from './campaign-settings.component';
import { blankDraft, channelLabel, cost, goalText, requestOf, sendText, stateOf, validateDraft } from './campaign-view';
import { CampaignsComponent } from './campaigns.component';

const campaign: Campaign = {
  id: 7, name: 'Salon', startsOn: '2026-11-01', endsOn: null, state: 'ACTIVE', channel: 'EVENT', goalMetric: 'LEADS', goalTarget: 40, budget: 18000,
  leads: 4, qualified: 2, won: 1,
};
const limit = { max: 20, open: 1, reached: false, message: null };
const summary: CampaignSummary = {
  campaigns: 3, active: 2, leads: 10, qualified: 5, won: 2, matching: 3, matchingActive: 2, matchingUpcoming: 0, matchingEnded: 1, channels: ['EVENT', 'REFERRAL'], limit,
};
const full = { max: 2, open: 2, reached: true, message: 'Le niveau Essentiel permet 2 campagnes en cours ou à venir. Passez au niveau Agence pour en ouvrir jusqu’à 20.' };
const overview = { steps: [{ statusCode: 'CRM_NEW', status: 'NEW', leads: 3 }, { statusCode: 'CRM_CLOSED_WON', status: 'WON', leads: 1 }], agents: [{ name: 'Omar Bennani', leads: 4, qualified: 2, won: 1 }], latest: [], contacts: 2, lastSend: null };
const page = <T>(content: T[]) => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: content.length ? 1 : 0 });
const quota = { period: '2026-12', whatsappMode: 'ATLAS', smsMode: 'ATLAS', counted: true, plan: 'AGENCE', seats: 6, includedUnits: 600, packUnits: 0, usedUnits: 412, remainingUnits: 188, smsUnits: 2, packSize: 500, packPriceHtCents: 0 };

@Component({
  standalone: true,
  imports: [DsFactListComponent, DsFactDirective],
  template: `<ds-fact-list><ng-template dsFact="Budget">18 000 MAD</ng-template>@if (more()) { <ng-template dsFact="Coût par lead">750 MAD</ng-template> }</ds-fact-list>`,
})
class FactsHost {
  readonly more = signal(false);
}

describe('campagnes', () => {
  let http: HttpTestingController;

  function setup(role: string, route?: { id?: string; query?: Record<string, string> }) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: AuthService, useValue: { hasRole: (r: string) => r === role } },
        ...(route ? [{
          provide: ActivatedRoute,
          useValue: { paramMap: of(convertToParamMap({ id: route.id ?? '' })), queryParamMap: of(convertToParamMap(route.query ?? {})), snapshot: { queryParamMap: convertToParamMap(route.query ?? {}) } },
        }] : []),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  }
  const text = (f: ComponentFixture<unknown>) => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const one = (url: string) => http.expectOne((r) => r.url === url);

  function list(role: string, s: CampaignSummary, rows: Campaign[]) {
    setup(role);
    const f = TestBed.createComponent(CampaignsComponent);
    f.detectChanges();
    one('/api/v1/campaigns').flush(page(rows));
    one('/api/v1/campaigns/summary').flush(s);
    f.detectChanges();
    return f;
  }

  function sheet(role: string, query: Record<string, string> = {}) {
    setup(role, { id: '7', query });
    const f = TestBed.createComponent(CampaignDetailComponent);
    one('/api/v1/campaigns/7').flush(campaign);
    one('/api/v1/campaigns/7/overview').flush(overview);
    f.detectChanges();
    return f;
  }

  function creation(query: Record<string, string> = {}) {
    setup('MANAGER', { query });
    const f = TestBed.createComponent(CampaignCreateComponent);
    f.detectChanges();
    return f;
  }

  it('écrit les chiffres, les dates, les canaux et les montants en français', () => {
    expect(campaignFigures(campaign)).toBe('4 leads · 2 qualifiés · 1 gagné');
    expect(campaignDates(campaign)).toBe('depuis le 01/11/2026');
    expect(channelLabel('WALK_IN')).toBe('Visite en agence');
    expect(channelLabel(null)).toBe('Canal non renseigné');
    expect(goalText('QUALIFIED', 1)).toBe('1 lead qualifié');
    expect(goalText('WON', 6)).toBe('6 leads gagnés');
    expect(cost(18000, 24)).toBe('750 MAD');
    expect(cost(63000, 62)).toBe('1 016 MAD');
    expect(cost(null, 24)).toBe('—');
    expect(cost(18000, 0)).toBe('—');
    expect(sendText({ queued: 7, refused: 1 })).toBe('7 messages mis en envoi, 1 refusé');
    expect(sendText({ queued: 1, refused: 0 })).toBe('1 message mis en envoi');
  });

  it('dit où en est une campagne et colore les étapes', () => {
    expect(stateOf('2026-11-01', null, '2026-12-27')).toBe('ACTIVE');
    expect(stateOf('2027-01-05', null, '2026-12-27')).toBe('UPCOMING');
    expect(stateOf(null, '2026-11-30', '2026-12-27')).toBe('ENDED');
    expect(stateOf(null, null, '2026-12-27')).toBe('ACTIVE');
    expect(statusBadge('CRM_NEW')).toBe('new');
    expect(statusBadge('CRM_QUALIFIED')).toBe('qualification');
    expect(statusBadge('CRM_VISIT_PLANNED')).toBe('rdv');
    expect(statusBadge('CRM_OFFER_RECEIVED')).toBe('info');
    expect(statusBadge('CRM_CLOSED_WON')).toBe('won');
    expect(statusBadge('CRM_CLOSED_LOST')).toBe('lost');
    expect(initials('Nadia Benali')).toBe('NB');
    expect(initials('  ')).toBe('');
  });

  it('contrôle une campagne avant de l’envoyer', () => {
    expect(validateDraft(blankDraft())).toEqual({ name: 'Donnez un nom à la campagne.', channel: 'Choisissez le canal de la campagne.' });
    const draft = { ...blankDraft(), name: ' Salon ', channel: 'EVENT' as const };
    expect(validateDraft({ ...draft, startsOn: '2026-12-10', endsOn: '2026-12-01' })).toEqual({ endsOn: 'La fin précède le début de la campagne.' });
    expect(validateDraft({ ...draft, metric: 'LEADS', target: '0' })).toEqual({ target: 'Indiquez un nombre à atteindre, à partir de 1.' });
    expect(validateDraft({ ...draft, target: '12' })).toEqual({ metric: 'Choisissez le chiffre visé.' });
    expect(validateDraft({ ...draft, budget: '12,5' })).toEqual({ budget: 'Indiquez un montant entier en dirhams, à partir de 1.' });
    expect(requestOf({ ...draft, metric: 'WON', target: '6', budget: '45000' }, [3, 9])).toEqual({
      name: 'Salon', startsOn: null, endsOn: null, channel: 'EVENT', goalMetric: 'WON', goalTarget: 6, budget: 45000, contactIds: [3, 9],
    });
    expect(requestOf(draft)).toEqual({ name: 'Salon', startsOn: null, endsOn: null, channel: 'EVENT', goalMetric: null, goalTarget: null, budget: null });
  });

  it('liste : chiffres clés, filtres comptés, canal, et l’objectif pour un manager', () => {
    const f = list('MANAGER', summary, [campaign]);
    const el = f.nativeElement as HTMLElement;
    expect(text(f)).toContain('Campagnes en cours');
    expect(text(f)).toContain('sur 3 campagnes');
    expect(text(f)).toContain('50 % des leads');
    expect(Array.from(el.querySelectorAll('ds-filter-chip')).map((c) => c.textContent!.replace(/\s+/g, ' ').trim())).toEqual(['Toutes 3', 'En cours 2', 'À venir 0', 'Terminées 1']);
    expect(Array.from(el.querySelectorAll('select[aria-label="Canal"] option')).map((o) => o.textContent!.trim())).toEqual(['Tous les canaux', 'Salon ou événement', 'Recommandation']);
    const row = el.querySelector('tbody tr')!;
    expect(row.querySelector('a')!.getAttribute('href')).toBe('/pro/campagnes/7');
    expect(row.querySelector('th')!.textContent).toContain('Salon ou événement');
    expect(row.querySelector('th')!.textContent).toContain('Objectif : 40 leads');
    expect(Array.from(row.querySelectorAll('td')).map((td) => td.getAttribute('data-label'))).toEqual(['Période', 'Leads', 'Qualifiés', 'Gagnés', 'Leads gagnés', 'État']);
    expect(Array.from(row.querySelectorAll('td')).map((td) => td.textContent!.trim()).slice(1, 4)).toEqual(['4', '2', '1']);
    expect(row.textContent).toContain('25 %');
    expect(row.textContent).toContain('En cours');
    expect(text(f)).not.toContain('Chiffres comptés sur les dossiers que vous voyez.');
  });

  it('liste : un agent ne voit ni l’objectif ni la création, et sait que ses chiffres sont les siens', () => {
    const f = list('AGENT', summary, [{ ...campaign, budget: null }]);
    expect(text(f)).not.toContain('Objectif :');
    expect(text(f)).not.toContain('Nouvelle campagne');
    expect(text(f)).toContain('Chiffres comptés sur les dossiers que vous voyez.');
  });

  it('liste : filtre par état et par canal, dans l’adresse puis dans la demande', async () => {
    const f = list('MANAGER', summary, [campaign]);
    const router = TestBed.inject(Router);
    await router.navigate([], { queryParams: { etat: 'ENDED', canal: 'REFERRAL', q: 'par' } });
    const r = one('/api/v1/campaigns');
    expect([r.request.params.get('state'), r.request.params.get('channel'), r.request.params.get('q')]).toEqual(['ENDED', 'REFERRAL', 'par']);
    const s = one('/api/v1/campaigns/summary');
    expect([s.request.params.get('channel'), s.request.params.get('q'), s.request.params.get('state')]).toEqual(['REFERRAL', 'par', null]);
    r.flush(page([]));
    s.flush({ ...summary, matching: 0, matchingActive: 0, matchingEnded: 0 });
    f.detectChanges();
    expect(text(f)).toContain('Aucun résultat pour cette recherche.');
  });

  it('liste : états vide, erreur et limite du niveau', () => {
    let f = list('MANAGER', { ...summary, campaigns: 0, matching: 0, channels: [] }, []);
    expect(text(f)).toContain('Aucune campagne pour l’instant.');
    expect(text(f)).toContain('Une campagne regroupe les leads venus d’une même action');
    expect((f.nativeElement as HTMLElement).querySelector('ds-kpi-card')).toBeNull();
    TestBed.resetTestingModule();

    f = list('AGENT', { ...summary, campaigns: 0, matching: 0, channels: [] }, []);
    expect(text(f)).toContain('Seuls les managers et l’administrateur gèrent les campagnes.');
    TestBed.resetTestingModule();

    f = list('MANAGER', { ...summary, limit: full }, [campaign]);
    expect(text(f)).toContain('Le niveau Essentiel permet 2 campagnes en cours ou à venir.');
    expect(text(f)).toContain('Voir les niveaux');
    const create = Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find((b) => b.textContent!.includes('Nouvelle campagne'))!;
    expect(create.disabled).toBe(true);
    TestBed.resetTestingModule();

    setup('MANAGER');
    f = TestBed.createComponent(CampaignsComponent);
    f.detectChanges();
    one('/api/v1/campaigns').flush(null, { status: 500, statusText: 'Erreur' });
    one('/api/v1/campaigns/summary');
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).querySelector('[role="alert"]')!.textContent).toContain('La liste n’a pas pu être chargée.');
  });

  it('agence en lecture seule : la note le dit et la création est indisponible', () => {
    setup('MANAGER');
    const access = TestBed.inject(AgencyAccessService);
    access.markReadOnly({ hasRole: () => false });
    const f = TestBed.createComponent(CampaignsComponent);
    f.detectChanges();
    one('/api/v1/campaigns').flush(page([campaign]));
    one('/api/v1/campaigns/summary').flush(summary);
    f.detectChanges();
    expect(text(f)).toContain(access.reason());
  });

  it('bilan par canal : classement, à retenir, et le coût par lead pour un manager', () => {
    const rows = [
      { channel: 'EVENT', campaigns: 2, leads: 62, qualified: 27, won: 11, budget: 63000, paidLeads: 62 },
      { channel: 'REFERRAL', campaigns: 1, leads: 9, qualified: 5, won: 3, budget: null, paidLeads: null },
      { channel: null, campaigns: 1, leads: 0, qualified: 0, won: 0, budget: null, paidLeads: null },
    ];
    setup('MANAGER');
    let f = TestBed.createComponent(CampaignChannelsComponent);
    one('/api/v1/campaigns/channels').flush(rows);
    one('/api/v1/campaigns/summary').flush(summary);
    f.detectChanges();
    const facts = Array.from((f.nativeElement as HTMLElement).querySelectorAll('dl > div')).map((d) => [d.querySelector('dt')!.textContent!.trim(), d.querySelector('dd')!.textContent!.trim()]);
    expect(facts).toEqual([
      ['Le plus de leads', 'Salon ou événement, 62 leads'],
      ['Meilleur taux de leads gagnés', 'Recommandation, 33 %'],
      ['Coût par lead le plus bas', 'Salon ou événement, 1 016 MAD'],
    ]);
    expect(text(f)).toContain('Canal non renseigné');
    const head = Array.from((f.nativeElement as HTMLElement).querySelectorAll('thead th')).map((th) => th.textContent!.trim());
    expect(head).toEqual(['Canal', 'Campagnes', 'Leads', 'Qualifiés', 'Gagnés', 'Leads gagnés', 'Coût par lead']);
    expect((f.nativeElement as HTMLElement).querySelector('tbody a')!.getAttribute('href')).toBe('/pro/campagnes?canal=EVENT');
    TestBed.resetTestingModule();

    setup('AGENT');
    f = TestBed.createComponent(CampaignChannelsComponent);
    one('/api/v1/campaigns/channels').flush(rows.map((r) => ({ ...r, budget: null, paidLeads: null })));
    one('/api/v1/campaigns/summary').flush(summary);
    f.detectChanges();
    expect(text(f)).not.toContain('Coût par lead');
    expect(text(f)).toContain('Chiffres comptés sur les dossiers que vous voyez.');
    TestBed.resetTestingModule();

    setup('MANAGER');
    f = TestBed.createComponent(CampaignChannelsComponent);
    one('/api/v1/campaigns/channels').flush([]);
    one('/api/v1/campaigns/summary').flush(summary);
    f.detectChanges();
    expect(text(f)).toContain('Le bilan compare les canaux dès qu’une campagne a reçu des leads.');
  });

  it('création : chaque étape est contrôlée, puis la campagne part avec ses contacts', async () => {
    const f = creation();
    const c = f.componentInstance;
    one('/api/v1/campaigns/summary').flush(summary);
    const submit = () => { c.submit(new Event('submit')); f.detectChanges(); };
    submit();
    expect(c.step()).toBe(0);
    expect(text(f)).toContain('Donnez un nom à la campagne.');
    expect(text(f)).toContain('Choisissez le canal de la campagne.');
    expect(text(f)).toContain('Campagne sans nom');

    c.edit({ ...c.draft(), name: 'Portes ouvertes', channel: 'EVENT', metric: 'LEADS', target: '40' });
    f.detectChanges();
    expect(text(f)).not.toContain('Donnez un nom à la campagne.');
    submit();
    expect(c.step()).toBe(1);
    expect(text(f)).toContain('Étape 2 sur 3');

    c.edit({ ...c.draft(), startsOn: '2026-12-10', endsOn: '2026-12-01', budget: '18000' });
    submit();
    expect(c.step()).toBe(1);
    expect(text(f)).toContain('La fin précède le début de la campagne.');
    expect(text(f)).toContain('Dates à corriger');
    c.edit({ ...c.draft(), endsOn: '2027-01-31' });
    submit();
    expect(c.step()).toBe(2);

    await new Promise((r) => setTimeout(r, 350));
    one('/api/v1/campaigns/candidates').flush(page([{ id: 3, displayName: 'Leila Tahiri', phone: '06 61 00 00 00', email: null, consentConfirmed: false }]));
    f.detectChanges();
    expect(text(f)).toContain('Leila Tahiri');
    expect(text(f)).toContain('Accord non confirmé');
    c.toggle(c.shown()[0], true);
    f.detectChanges();
    expect(text(f)).toContain('1 contact à inscrire');
    expect(text(f)).toContain('40 leads');

    submit();
    const post = one('/api/v1/campaigns');
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ name: 'Portes ouvertes', startsOn: '2026-12-10', endsOn: '2027-01-31', channel: 'EVENT', goalMetric: 'LEADS', goalTarget: 40, budget: 18000, contactIds: [3] });
    post.flush(null, { status: 500, statusText: 'Erreur' });
    one('/api/v1/campaigns/summary').flush(summary);
    f.detectChanges();
    expect((f.nativeElement as HTMLElement).querySelector('[role="alert"]')!.textContent).toContain('La campagne n’a pas pu être créée. Vos saisies sont gardées.');
    expect(text(f)).toContain('Réessayer');
    expect(c.draft().name).toBe('Portes ouvertes');
    expect(c.picked().size).toBe(1);

    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    submit();
    one('/api/v1/campaigns').flush({ ...campaign, id: 12 });
    expect(navigate).toHaveBeenCalledWith(['/pro/campagnes', 12]);
  });

  it('création : limite du niveau atteinte, copie d’une campagne, et réservée aux managers', () => {
    let f = creation();
    one('/api/v1/campaigns/summary').flush({ ...summary, limit: full });
    f.detectChanges();
    expect(text(f)).toContain('Passez au niveau Agence pour en ouvrir jusqu’à 20.');
    f.componentInstance.edit({ ...blankDraft(), name: 'Salon', channel: 'EVENT' });
    f.componentInstance.submit(new Event('submit'));
    expect(f.componentInstance.step()).toBe(0);
    TestBed.resetTestingModule();

    f = creation({ copie: '7' });
    one('/api/v1/campaigns/7').flush(campaign);
    one('/api/v1/campaigns/summary').flush(summary);
    f.detectChanges();
    expect(f.componentInstance.draft()).toEqual({ name: 'Salon (copie)', channel: 'EVENT', metric: 'LEADS', target: '40', startsOn: '', endsOn: '', budget: '18000' });
    TestBed.resetTestingModule();

    setup('AGENT', {});
    f = TestBed.createComponent(CampaignCreateComponent);
    f.detectChanges();
    expect(text(f)).toContain('Seuls les managers et l’administrateur gèrent les campagnes.');
    expect((f.nativeElement as HTMLElement).querySelector('form')).toBeNull();
  });

  it('fiche : un manager voit l’objectif, le budget, ses agents et les cinq onglets', () => {
    const f = sheet('MANAGER');
    const tabs = Array.from((f.nativeElement as HTMLElement).querySelectorAll('[role="tab"]')).map((t) => t.textContent!.replace(/\s+/g, ' ').trim());
    expect(tabs).toEqual(['Vue d’ensemble', 'Leads 4', 'Contacts inscrits 2', 'Relance', 'Réglages']);
    expect(text(f)).toContain('4 leads · 2 qualifiés · 1 gagné');
    expect(text(f)).toContain('Dupliquer');
    expect(text(f)).toContain('Objectif et budget');
    expect(text(f)).toContain('4 sur 40 · 10 %');
    expect(text(f)).toContain('Il en manque 36.');
    const facts = Array.from((f.nativeElement as HTMLElement).querySelectorAll('dl > div')).map((d) => [d.querySelector('dt')!.textContent!.trim(), d.querySelector('dd')!.textContent!.trim()]);
    expect(facts).toEqual([['Budget', '18 000 MAD'], ['Coût par lead', '4 500 MAD'], ['Coût par lead gagné', '18 000 MAD']]);
    expect(text(f)).toContain('Omar Bennani');
    expect(text(f)).toContain('Aucune relance envoyée pour cette campagne.');
    expect(text(f)).toContain('2 contacts inscrits.');
    expect(Array.from((f.nativeElement as HTMLElement).querySelectorAll('[aria-label="Leads par étape"] li')).map((li) => li.textContent!.replace(/\s+/g, ' ').trim())).toEqual(['Nouveau3', 'Gagné1']);
  });

  it('fiche : un agent voit ses leads, pas la relance ni les réglages', () => {
    let f = sheet('AGENT');
    const tabs = Array.from((f.nativeElement as HTMLElement).querySelectorAll('[role="tab"]')).map((t) => t.textContent!.replace(/\s+/g, ' ').trim());
    expect(tabs).toEqual(['Vue d’ensemble', 'Leads 4', 'Contacts inscrits 2']);
    expect(text(f)).not.toContain('Dupliquer');
    expect(text(f)).not.toContain('Objectif et budget');
    expect(text(f)).toContain('Derniers leads');
    expect(text(f)).toContain('Aucun de vos dossiers ne vient de cette campagne.');
    expect(text(f)).toContain('Chiffres comptés sur les dossiers que vous voyez.');
    TestBed.resetTestingModule();

    f = sheet('AGENT', { onglet: 'reglages' });
    expect(text(f)).toContain('Seuls les managers et l’administrateur gèrent les campagnes.');
    expect((f.nativeElement as HTMLElement).querySelector('app-campaign-settings')).toBeNull();
  });

  it('fiche : campagne sans lead ni contact, et campagne introuvable', () => {
    setup('MANAGER', { id: '7' });
    let f = TestBed.createComponent(CampaignDetailComponent);
    one('/api/v1/campaigns/7').flush({ ...campaign, leads: 0, qualified: 0, won: 0, goalMetric: null, goalTarget: null, budget: null });
    one('/api/v1/campaigns/7/overview').flush({ steps: [], agents: [], latest: [], contacts: 0, lastSend: null });
    f.detectChanges();
    expect(text(f)).toContain('Aucun lead ne vient encore de cette campagne.');
    expect(text(f)).toContain('Inscrire un contact');
    TestBed.resetTestingModule();

    setup('MANAGER', { id: '8' });
    f = TestBed.createComponent(CampaignDetailComponent);
    one('/api/v1/campaigns/8').flush(null, { status: 404, statusText: 'Introuvable' });
    one('/api/v1/campaigns/8/overview');
    f.detectChanges();
    expect(text(f)).toContain('Campagne introuvable');
  });

  it('leads : filtres comptés, colonne Agent pour un manager, et filtre envoyé au serveur', () => {
    setup('MANAGER');
    const f = TestBed.createComponent(CampaignLeadsComponent);
    f.componentRef.setInput('campaignId', 7);
    f.componentRef.setInput('manager', true);
    f.detectChanges();
    const lead = { dossierId: 31, client: 'Amine Berrada', caseType: 'CRM_LEAD_BUY', statusCode: 'CRM_QUALIFIED', status: 'QUALIFIED', qualified: true, agent: 'Omar Bennani', receivedAt: '2026-12-20T10:00:00' };
    const sansFlux = { ...lead, dossierId: 32, client: 'Leila Idrissi', statusCode: null, status: 'NEW', qualified: false };
    one('/api/v1/campaigns/7/leads').flush({ page: page([lead, sansFlux]), all: 4, qualified: 2, won: 1, lost: 0 });
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(Array.from(el.querySelectorAll('ds-filter-chip')).map((c) => c.textContent!.replace(/\s+/g, ' ').trim())).toEqual(['Tous 4', 'Qualifiés 2', 'Gagnés 1', 'Perdus 0']);
    expect(Array.from(el.querySelectorAll('thead th')).map((th) => th.textContent!.trim())).toEqual(['Client', 'Projet', 'Étape', 'Agent', 'Reçu le']);
    expect(el.querySelector('tbody a')!.getAttribute('href')).toBe('/pro/dossiers/31');
    expect(Array.from(el.querySelectorAll('tbody ds-badge')).map((b) => b.textContent!.trim())).toEqual(['Qualifié', 'Nouveau']);
    expect(text(f)).toContain('Achat');
    expect(text(f)).toContain('20/12/2026');
    f.componentInstance.choose('LOST');
    const r = one('/api/v1/campaigns/7/leads');
    expect(r.request.params.get('filter')).toBe('LOST');
    r.flush({ page: page([]), all: 4, qualified: 2, won: 1, lost: 0 });
    f.detectChanges();
    expect(text(f)).toContain('Aucun lead dans ce filtre.');
  });

  it('contacts : la part des accords, puis une inscription relit la liste', () => {
    setup('AGENT');
    const f = TestBed.createComponent(CampaignContactsComponent);
    f.componentRef.setInput('campaignId', 7);
    f.detectChanges();
    const people = [
      { id: 3, displayName: 'Leila Tahiri', phone: '06 61 00 00 00', email: null, consentConfirmed: true },
      { id: 4, displayName: 'Hicham Lahlou', phone: null, email: 'h@exemple.ma', consentConfirmed: false },
    ];
    one('/api/v1/campaigns/7/contacts').flush(page(people));
    one('/api/v1/campaigns/7/contacts/consents').flush({ total: 2, confirmed: 1 });
    f.detectChanges();
    expect(text(f)).toContain('Contacts inscrits (2)');
    expect(text(f)).toContain('1 sur 2 contacts');
    expect((f.nativeElement as HTMLElement).querySelector('[role="progressbar"]')!.getAttribute('aria-valuenow')).toBe('50');
    expect(Array.from((f.nativeElement as HTMLElement).querySelectorAll('[aria-label="Contacts inscrits"] ds-badge')).map((b) => b.textContent!.trim())).toEqual(['Accord confirmé', 'Accord non confirmé']);
    const changed: number[] = [];
    f.componentInstance.changed.subscribe((n) => changed.push(n));
    f.componentInstance.add({ id: 9, label: 'Nadia' });
    const put = one('/api/v1/campaigns/7/contacts/9');
    expect(put.request.method).toBe('PUT');
    put.flush(null);
    expect(changed).toEqual([3]);
    one('/api/v1/campaigns/7/contacts');
    one('/api/v1/campaigns/7/contacts/consents');
  });

  function relance(q: object = quota) {
    setup('MANAGER');
    const f = TestBed.createComponent(CampaignMessageComponent);
    f.componentRef.setInput('campaignId', 7);
    f.componentRef.setInput('contacts', 3);
    f.detectChanges();
    one('/api/v1/message-quota').flush(q);
    one('/api/v1/campaigns/7/messages/sends').flush([{ sentAt: '2026-12-16T09:00:00', language: 'fr', by: 'Yasmine Alaoui', queued: 7, refused: 1 }]);
    f.detectChanges();
    return f;
  }

  it('relance : annonce les destinataires, puis envoie à ce nombre exact après confirmation', () => {
    const f = relance();
    expect(text(f)).toContain('412 sur 600');
    expect(text(f)).toContain('Niveau Agence, 6 utilisateurs. Un message à modèle compte pour 1.');
    expect(text(f)).toContain('16/12/2026 · Français');
    expect(text(f)).toContain('7 messages mis en envoi, 1 refusé');
    expect(text(f)).toContain('par Yasmine Alaoui');
    f.componentInstance.check();
    const audience = () => one('/api/v1/campaigns/7/messages/audience');
    audience().flush({ total: 3, ready: 2, example: 'Bonjour Salma', excluded: [{ text: 'Pas d’accord.', count: 1 }] });
    f.detectChanges();
    expect(text(f)).toContain('2 contacts sur 3');
    expect(text(f)).toContain('Pas d’accord.');
    f.componentInstance.confirming.set(true);
    f.componentInstance.send();
    const post = one('/api/v1/campaigns/7/messages');
    expect(post.request.body).toEqual({ language: 'fr', expected: 2 });
    post.flush({ sent: 2, failed: 0 });
    one('/api/v1/message-quota');
    one('/api/v1/campaigns/7/messages/sends');
    audience();
  });

  it('relance : messages inclus épuisés, seuil de 80 %, et campagne sans inscrit', () => {
    let f = relance({ ...quota, usedUnits: 600, remainingUnits: 0 });
    expect((f.nativeElement as HTMLElement).querySelector('[role="alert"]')!.textContent).toContain('Messages inclus épuisés ce mois.');
    expect(text(f)).toContain('dès l’ajout d’un pack de 500 messages');
    f.componentInstance.audience.set({ total: 3, ready: 2, example: null, excluded: [] });
    f.detectChanges();
    const send = Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find((b) => b.textContent!.includes('Envoyer la relance'))!;
    expect(send.disabled).toBe(true);
    TestBed.resetTestingModule();

    f = relance({ ...quota, usedUnits: 492, remainingUnits: 108 });
    expect(text(f)).toContain('80 % des messages inclus utilisés.');
    TestBed.resetTestingModule();

    setup('MANAGER');
    f = TestBed.createComponent(CampaignMessageComponent);
    f.componentRef.setInput('campaignId', 7);
    f.componentRef.setInput('contacts', 0);
    f.detectChanges();
    expect(text(f)).toContain('La relance part aux contacts inscrits dans la campagne.');
  });

  it('réglages : rien ne part tant qu’un champ est faux, puis tout est enregistré', () => {
    setup('MANAGER');
    const f = TestBed.createComponent(CampaignSettingsComponent);
    f.componentRef.setInput('campaign', campaign);
    f.detectChanges();
    const c = f.componentInstance;
    c.edit({ ...c.draft(), name: '' });
    c.save(new Event('submit'));
    f.detectChanges();
    expect(text(f)).toContain('Donnez un nom à la campagne.');
    http.expectNone('/api/v1/campaigns/7');
    c.edit({ ...c.draft(), name: 'Salon de Tanger', budget: '' });
    c.save(new Event('submit'));
    const put = one('/api/v1/campaigns/7');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ name: 'Salon de Tanger', startsOn: '2026-11-01', endsOn: null, channel: 'EVENT', goalMetric: 'LEADS', goalTarget: 40, budget: null });
    const saved: Campaign[] = [];
    c.saved.subscribe((x) => saved.push(x));
    put.flush({ ...campaign, name: 'Salon de Tanger', budget: null });
    expect(saved[0].name).toBe('Salon de Tanger');
  });

  it('design system : cartes de choix, jauge légendée et liste de faits', () => {
    TestBed.configureTestingModule({});
    const cards = TestBed.createComponent(DsChoiceCardsComponent);
    cards.componentRef.setInput('legend', 'Canal');
    cards.componentRef.setInput('name', 'canal');
    cards.componentRef.setInput('choices', [{ value: 'EVENT', label: 'Salon ou événement', description: 'Salon, portes ouvertes' }, { value: 'WEB', label: 'Site web' }]);
    cards.componentRef.setInput('error', 'Choisissez le canal de la campagne.');
    cards.detectChanges();
    const set = (cards.nativeElement as HTMLElement).querySelector('fieldset')!;
    expect(set.getAttribute('aria-invalid')).toBe('true');
    expect(set.getAttribute('aria-describedby')).toBe('canal-err');
    expect(set.querySelector('#canal-err')!.textContent).toBe('Choisissez le canal de la campagne.');
    const picked: string[] = [];
    cards.componentInstance.valueChange.subscribe((v) => picked.push(v));
    const radios = set.querySelectorAll('input[type="radio"]') as NodeListOf<HTMLInputElement>;
    expect(Array.from(radios).map((r) => r.name)).toEqual(['canal', 'canal']);
    radios[1].dispatchEvent(new Event('change'));
    expect(picked).toEqual(['WEB']);

    const gauge = TestBed.createComponent(DsGaugeComponent);
    gauge.componentRef.setInput('label', 'Objectif : 40 leads');
    gauge.componentRef.setInput('value', '52 sur 40 · 130 %');
    gauge.componentRef.setInput('percent', 130);
    gauge.componentRef.setInput('hint', 'Objectif dépassé.');
    gauge.detectChanges();
    const bar = (gauge.nativeElement as HTMLElement).querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-valuenow')).toBe('100');
    expect(bar.getAttribute('aria-label')).toBe('Objectif : 40 leads');
    expect((gauge.nativeElement as HTMLElement).textContent).toContain('Objectif dépassé.');

    const facts = TestBed.createComponent(FactsHost);
    facts.detectChanges();
    const rows = () => Array.from((facts.nativeElement as HTMLElement).querySelectorAll('dl.ds-facts > div')).map((d) => [d.querySelector('dt')!.textContent!.trim(), d.querySelector('dd')!.textContent!.trim()]);
    expect(rows()).toEqual([['Budget', '18 000 MAD']]);
    facts.componentInstance.more.set(true);
    facts.detectChanges();
    expect(rows()).toEqual([['Budget', '18 000 MAD'], ['Coût par lead', '750 MAD']]);
  });
});
