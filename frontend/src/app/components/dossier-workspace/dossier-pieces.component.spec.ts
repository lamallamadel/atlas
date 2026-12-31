import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AgencyAccessService } from '../../services/agency-access.service';
import { DossierPiece, DossierPieceApiService, DossierPieces } from '../../services/dossier-piece-api.service';
import { dossierType } from '../../utils/dossier-types';
import { DossierPiecesComponent, pieceProof } from './dossier-pieces.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => text(b) === label);

const piece = (over: Partial<DossierPiece>): DossierPiece => ({
  code: 'ID_CARD', label: 'Carte d’identité', received: false, source: null, documents: [], seenOnSite: false, seenBy: null, seenAt: null,
  signedAt: null, ...over,
});

const pieces = (list: DossierPiece[], caseType = 'CRM_LEAD_BUY'): DossierPieces =>
  ({ dossierId: 12, caseType, total: list.length, received: list.filter(p => p.received).length, pieces: list });

const BUY = pieces([
  piece({ received: true, source: 'DOCUMENT', documents: [{ id: 5, fileName: 'cin-recto.pdf' }, { id: 6, fileName: 'cin-verso.pdf' }] }),
  piece({ code: 'BANK_AGREEMENT', label: 'Accord de principe de la banque' }),
  piece({ code: 'DOWN_PAYMENT_PROOF', label: 'Justificatif d’apport', received: true, source: 'SEEN_ON_SITE', seenOnSite: true, seenBy: 'Karim Alami', seenAt: '2026-12-30T10:00:00' }),
]);

describe('DossierPiecesComponent (SF-03 EX-CRM-059 à 061)', () => {
  function create(over: Partial<Record<keyof DossierPieceApiService, unknown>> = {}, caseType = 'CRM_LEAD_BUY', readOnly = false) {
    const api = { pieces: vi.fn(() => of(BUY)), markSeen: vi.fn(), unmarkSeen: vi.fn(), ...over };
    TestBed.configureTestingModule({
      imports: [DossierPiecesComponent],
      providers: [
        { provide: DossierPieceApiService, useValue: api },
        { provide: AgencyAccessService, useValue: { readOnly: () => readOnly, reason: () => 'Abonnement en lecture seule' } },
      ],
    });
    const fixture = TestBed.createComponent(DossierPiecesComponent);
    fixture.componentRef.setInput('dossierId', 12);
    fixture.componentRef.setInput('type', dossierType(caseType));
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, api };
  }

  it('titre du type, jauge nommée et état de chaque pièce avec ce qui la prouve', () => {
    const { el, api } = create();
    expect(api.pieces).toHaveBeenCalledWith(12);
    expect(text(el.querySelector('h2'))).toBe('Pièces de l’acquéreur');
    expect(text(el.querySelector('.dp-gauge'))).toContain('Pièces reçues 2 sur 3');
    const bar = el.querySelector('[role="progressbar"]')!;
    expect(bar.getAttribute('aria-label')).toBe('Pièces reçues : 2 sur 3');
    expect(bar.getAttribute('aria-valuenow')).toBe('67');
    const items = [...el.querySelectorAll('li')].map(li => [text(li.querySelector('.dp-item__head')), text(li.querySelector('p'))]);
    expect(items).toEqual([
      ['Carte d’identité Reçue', 'cin-recto.pdf, cin-verso.pdf'],
      ['Accord de principe de la banque Attendue', ''],
      ['Justificatif d’apport Reçue', 'Vue sur place par Karim Alami le 30 décembre 2026'],
    ]);
    expect(text(el)).toContain('déposez-le dans l’onglet « Compromis et documents » en choisissant la pièce');
  });

  it('« Vue sur place » n’est proposée que pour une pièce attendue, « Retirer la mention » que là où elle est posée', () => {
    const { el } = create();
    const labels = [...el.querySelectorAll('li')].map(li => [...li.querySelectorAll('button')].map(b => b.getAttribute('aria-label')));
    expect(labels).toEqual([[], ['Vue sur place : Accord de principe de la banque'], ['Retirer la mention « vue sur place » : Justificatif d’apport']]);
  });

  it('mention posée : une seule demande, la carte se met à jour et prévient la fiche', () => {
    const answer = new Subject<DossierPieces>();
    const { fixture, el, api } = create({ markSeen: vi.fn(() => answer) });
    const changed: DossierPieces[] = [];
    fixture.componentInstance.changed.subscribe(d => changed.push(d));
    button(el, 'Vue sur place')!.click();
    fixture.componentInstance.mark(BUY.pieces[1]);
    expect(api.markSeen).toHaveBeenCalledTimes(1);
    expect(api.markSeen).toHaveBeenCalledWith(12, 'BANK_AGREEMENT');
    const after = pieces(BUY.pieces.map(p => p.code === 'BANK_AGREEMENT' ? { ...p, received: true, source: 'SEEN_ON_SITE' as const, seenOnSite: true, seenBy: 'Karim Alami', seenAt: '2026-12-31T09:00:00' } : p));
    answer.next(after);
    fixture.detectChanges();
    expect(text(el.querySelector('.dp-gauge'))).toContain('3 sur 3');
    expect(el.querySelector('.ds-progress')!.className).toContain('success');
    expect(changed).toEqual([after]);
  });

  it('mention retirée : la demande part avec le code de la pièce', () => {
    const { el, api } = create({ unmarkSeen: vi.fn(() => of(BUY)) });
    button(el, 'Retirer la mention')!.click();
    expect(api.unmarkSeen).toHaveBeenCalledWith(12, 'DOWN_PAYMENT_PROOF');
  });

  it('refus du serveur : son texte est montré près des pièces, rien ne change', () => {
    const refused = vi.fn(() => throwError(() => ({ status: 400, error: { detail: 'Cette pièce n’est pas attendue pour ce type de dossier.' } })));
    const { fixture, el } = create({ markSeen: refused });
    button(el, 'Vue sur place')!.click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Cette pièce n’est pas attendue pour ce type de dossier.');
    expect(text(el.querySelector('.dp-gauge'))).toContain('2 sur 3');
  });

  it('agence en lecture seule : le bouton est annoncé indisponible et n’envoie rien', () => {
    const { el, api } = create({}, 'CRM_LEAD_BUY', true);
    const b = button(el, 'Vue sur place')!;
    expect(b.getAttribute('aria-disabled')).toBe('true');
    b.click();
    expect(api.markSeen).not.toHaveBeenCalled();
  });

  it('type sans pièce attendue : la carte ne prend aucune place', () => {
    const { el } = create({ pieces: vi.fn(() => of(pieces([], 'CRM_LEAD'))) }, 'CRM_LEAD');
    expect(el.querySelector('h2')).toBeNull();
    expect(el.style.display).toBe('none');
  });

  it('lecture en échec : le dire, et proposer de réessayer', () => {
    let fail = true;
    const read = vi.fn(() => fail ? throwError(() => ({ status: 500 })) : of(BUY));
    const { fixture, el } = create({ pieces: read });
    expect(text(el.querySelector('[role="alert"]'))).toBe('Les pièces n’ont pas pu être chargées.');
    fail = false;
    button(el, 'Réessayer')!.click();
    fixture.detectChanges();
    expect(read).toHaveBeenCalledTimes(2);
    expect(text(el.querySelector('.dp-gauge'))).toContain('2 sur 3');
  });

  it('mandat : titre « Pièces du bien » et mandat signé sur Atlas daté', () => {
    const signed = pieces([piece({ code: 'SIGNED_MANDATE', label: 'Mandat signé', received: true, source: 'SIGNED_ON_ATLAS', signedAt: '2026-12-20T15:30:00' })], 'CRM_MANDATE_SALE');
    const { el } = create({ pieces: vi.fn(() => of(signed)) }, 'CRM_MANDATE_SALE');
    expect(text(el.querySelector('h2'))).toBe('Pièces du bien');
    expect(text(el.querySelector('.dp-item__head'))).toBe('Mandat signé Reçue');
    expect(text(el.querySelector('li p'))).toBe('Signé sur Atlas le 20 décembre 2026');
    expect(el.querySelectorAll('li button').length).toBe(0);
    expect(text(el)).toContain('« Mandat et documents »');
  });

  it('pieceProof : rien tant que la pièce est attendue, toutes les preuves sinon', () => {
    expect(pieceProof(piece({}))).toBe('');
    expect(pieceProof(piece({ documents: [{ id: 1, fileName: 'a.pdf' }], seenOnSite: true, seenBy: null, seenAt: null }))).toBe('a.pdf · Vue sur place');
  });
});
