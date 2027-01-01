import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AgencyAccessService } from '../../services/agency-access.service';
import {
  DossierRetainedCandidate, DossierRetainedCandidateApiService, RetainedCandidate, RetainedCandidateOption,
} from '../../services/dossier-retained-candidate-api.service';
import { DossierRetainedCandidateComponent, retainedCandidateHint } from './dossier-retained-candidate.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => text(b) === label);
const named = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => b.getAttribute('aria-label') === label);

const candidate = (over: Partial<RetainedCandidate> = {}): RetainedCandidate => ({
  dossierId: 31, name: 'Salma Idrissi', visible: true, received: 2, total: 4,
  missing: ['Bulletins de salaire', 'Caution solidaire'], complete: false, ...over,
});

const retained = (over: Partial<DossierRetainedCandidate> = {}): DossierRetainedCandidate => ({
  dossierId: 12, candidate: candidate(), retainedBy: 'Amine Tazi', retainedAt: '2027-01-12T10:00:00',
  completeStageReached: false, hint: 'NONE', ...over,
});

const NONE = retained({ candidate: null, retainedBy: null, retainedAt: null });

const OPTIONS: RetainedCandidateOption[] = [
  { dossierId: 31, name: 'Salma Idrissi', statusCode: 'CRM_APPLICATION_RECEIVED', onListing: true, retained: false },
  { dossierId: 44, name: null, statusCode: null, onListing: false, retained: false },
];

describe('DossierRetainedCandidateComponent (SF-03 EX-CRM-087 à 089)', () => {
  function create(over: Partial<Record<keyof DossierRetainedCandidateApiService, unknown>> = {}, readOnly = false) {
    const api = {
      read: vi.fn(() => of(retained())), options: vi.fn(() => of(OPTIONS)),
      retain: vi.fn(() => of(retained())), release: vi.fn(() => of(NONE)), ...over,
    };
    TestBed.configureTestingModule({
      imports: [DossierRetainedCandidateComponent],
      providers: [
        provideRouter([]),
        { provide: DossierRetainedCandidateApiService, useValue: api },
        { provide: AgencyAccessService, useValue: { readOnly: () => readOnly, reason: () => 'Abonnement en lecture seule' } },
      ],
    });
    const fixture = TestBed.createComponent(DossierRetainedCandidateComponent);
    fixture.componentRef.setInput('dossierId', 12);
    fixture.componentRef.setInput('statusCode', 'CRM_MANDATE_LISTED');
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, api };
  }

  it('CA-CRM-49 : le candidat retenu, un lien vers son dossier, ses pièces reçues et celles qui manquent', () => {
    const { el, api } = create();
    expect(api.read).toHaveBeenCalledTimes(1);
    expect(api.read).toHaveBeenCalledWith(12);
    expect(text(el.querySelector('h2'))).toBe('Candidat retenu');
    const link = el.querySelector<HTMLAnchorElement>('a.rc-link')!;
    expect(text(link)).toBe('Salma Idrissi');
    expect(link.getAttribute('href')).toBe('/pro/dossiers/31');
    expect(text(el.querySelector('.rc-gauge'))).toContain('Pièces reçues 2 sur 4');
    const bar = el.querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-label')).toBe('Pièces du candidat reçues : 2 sur 4');
    expect(bar.getAttribute('aria-valuenow')).toBe('50');
    expect([...el.querySelectorAll('.rc-missing li')].map(text)).toEqual(['Bulletins de salaire', 'Caution solidaire']);
    expect(text(el)).toContain('Retenu par Amine Tazi le 12 janvier 2027.');
    expect(named(el, 'Changer de candidat retenu')).toBeTruthy();
    expect(named(el, 'Retirer le candidat retenu')).toBeTruthy();
  });

  it('aucun candidat : la carte dit à quoi elle sert et propose d’en choisir un', () => {
    const { el } = create({ read: vi.fn(() => of(NONE)) });
    expect(text(el)).toContain('Reliez ce mandat au dossier du locataire que le bailleur retient');
    expect(button(el, 'Choisir un candidat')).toBeTruthy();
    expect(el.querySelector('a.rc-link')).toBeNull();
    expect(el.querySelector('[role="progressbar"]')).toBeNull();
  });

  it('CA-CRM-50 : candidat non attribué à l’utilisateur, ni nom, ni lien, ni pièces', () => {
    const masked = retained({ candidate: candidate({ dossierId: null, name: null, visible: false, received: 0, total: 0, missing: [] }) });
    const { el } = create({ read: vi.fn(() => of(masked)) });
    expect(text(el)).toContain('Un candidat est retenu, mais son dossier ne vous est pas attribué');
    expect(el.querySelector('a.rc-link')).toBeNull();
    expect(el.querySelector('[role="progressbar"]')).toBeNull();
    expect(text(el)).not.toContain('Salma');
  });

  it('phrase sur « Dossier complet » : prêt, pièces manquantes, sans candidat', () => {
    expect(retainedCandidateHint(retained())).toBeNull();
    expect(retainedCandidateHint(retained({ hint: 'READY_FOR_COMPLETE' }))).toEqual({
      text: 'Toutes les pièces du candidat sont reçues : le mandat peut passer à « Dossier complet ».', warning: false,
    });
    expect(retainedCandidateHint(retained({ hint: 'PIECES_MISSING' }))?.warning).toBe(true);
    expect(retainedCandidateHint(retained({ hint: 'NO_CANDIDATE' }))?.warning).toBe(true);

    const { el } = create({ read: vi.fn(() => of(retained({ candidate: null, completeStageReached: true, hint: 'NO_CANDIDATE' }))) });
    expect(text(el.querySelector('.rc-warning'))).toBe('Le mandat est à « Dossier complet » sans candidat retenu : reliez-le au dossier du locataire.');
  });

  it('choix : les dossiers de locataire, leur étape, ceux du bien signalés ; « Retenir » écrit une fois et prévient la fiche', () => {
    const answer = new Subject<DossierRetainedCandidate>();
    const { fixture, el, api } = create({ read: vi.fn(() => of(NONE)), retain: vi.fn(() => answer) });
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);

    button(el, 'Choisir un candidat')!.click();
    fixture.detectChanges();
    expect(api.options).toHaveBeenCalledWith(12, '');
    expect(el.querySelector('input[type="search"]')).toBeTruthy();
    const rows = [...el.querySelectorAll('.rc-option')].map(li => text(li.querySelector('.rc-option__who')));
    expect(rows[0]).toContain('Salma Idrissi');
    expect(rows[0]).toContain('Sur une annonce de ce bien');
    expect(rows[1]).toBe('Dossier n° 44');

    named(el, 'Retenir Salma Idrissi')!.click();
    named(el, 'Retenir Salma Idrissi')!.click();
    expect(api.retain).toHaveBeenCalledTimes(1);
    expect(api.retain).toHaveBeenCalledWith(12, 31);

    answer.next(retained());
    fixture.detectChanges();
    expect(changed).toBe(1);
    expect(el.querySelector('.rc-picker')).toBeNull();
    expect(text(el.querySelector('a.rc-link'))).toBe('Salma Idrissi');
  });

  it('recherche : la demande part après une pause, avec le texte saisi ; rien trouvé se dit', () => {
    vi.useFakeTimers();
    try {
      const options = vi.fn((_: number, q: string) => of(q ? [] : OPTIONS));
      const { fixture, el, api } = create({ read: vi.fn(() => of(NONE)), options });
      button(el, 'Choisir un candidat')!.click();
      fixture.detectChanges();
      fixture.componentInstance.search('zz');
      fixture.componentInstance.search('zzz');
      expect(api.options).toHaveBeenCalledTimes(1);
      vi.advanceTimersByTime(300);
      fixture.detectChanges();
      expect(api.options).toHaveBeenCalledTimes(2);
      expect(api.options).toHaveBeenLastCalledWith(12, 'zzz');
      expect(text(el.querySelector('[role="status"]'))).toBe('Aucun dossier de locataire en cours ne correspond à cette recherche.');
    } finally {
      vi.useRealTimers();
    }
  });

  it('« Annuler » referme le choix sans rien écrire', () => {
    const { fixture, el, api } = create();
    named(el, 'Changer de candidat retenu')!.click();
    fixture.detectChanges();
    expect(el.querySelector('.rc-picker')).toBeTruthy();
    button(el, 'Annuler')!.click();
    fixture.detectChanges();
    expect(el.querySelector('.rc-picker')).toBeNull();
    expect(api.retain).not.toHaveBeenCalled();
  });

  it('« Retirer » : la carte revient à « Choisir un candidat » et prévient la fiche', () => {
    const { fixture, el, api } = create();
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);
    named(el, 'Retirer le candidat retenu')!.click();
    fixture.detectChanges();
    expect(api.release).toHaveBeenCalledWith(12);
    expect(changed).toBe(1);
    expect(button(el, 'Choisir un candidat')).toBeTruthy();
  });

  it('refus du serveur : son message s’affiche, le candidat reste, la fiche n’est pas prévenue', () => {
    const refuse = vi.fn(() => throwError(() => ({ error: { detail: 'Ce dossier de locataire est clos.' } })));
    const { fixture, el } = create({ read: vi.fn(() => of(NONE)), retain: refuse });
    let changed = 0;
    fixture.componentInstance.changed.subscribe(() => changed++);
    button(el, 'Choisir un candidat')!.click();
    fixture.detectChanges();
    named(el, 'Retenir Salma Idrissi')!.click();
    fixture.detectChanges();
    expect(text(el.querySelector('.rc-error'))).toBe('Ce dossier de locataire est clos.');
    expect(changed).toBe(0);
    expect(el.querySelector('.rc-picker')).toBeTruthy();
  });

  it('l’étape du mandat change sur la fiche : la carte se relit, une seule fois', () => {
    const { fixture, api } = create();
    expect(api.read).toHaveBeenCalledTimes(1);
    fixture.componentRef.setInput('statusCode', 'CRM_MANDATE_FILE_COMPLETE');
    fixture.detectChanges();
    expect(api.read).toHaveBeenCalledTimes(2);
    fixture.detectChanges();
    expect(api.read).toHaveBeenCalledTimes(2);
  });

  it('lecture en échec : « Réessayer » relit', () => {
    const read = vi.fn().mockReturnValueOnce(throwError(() => new Error('réseau'))).mockReturnValue(of(retained()));
    const { fixture, el } = create({ read });
    expect(text(el.querySelector('[role="alert"]'))).toBe('Cette carte n’a pas pu être chargée.');
    button(el, 'Réessayer')!.click();
    fixture.detectChanges();
    expect(text(el.querySelector('a.rc-link'))).toBe('Salma Idrissi');
  });

  it('agence en lecture seule : le bouton est annoncé indisponible et n’envoie rien', () => {
    const { el, api } = create({}, true);
    const b = button(el, 'Retirer')!;
    expect(b.getAttribute('aria-disabled')).toBe('true');
    b.click();
    expect(api.release).not.toHaveBeenCalled();
  });
});
