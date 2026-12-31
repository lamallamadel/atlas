import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AgencyAccessService } from '../../services/agency-access.service';
import { DossierPieceApiService, PieceTypeRules } from '../../services/dossier-piece-api.service';
import { PieceRulesComponent } from './piece-rules.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => text(b) === label || b.getAttribute('aria-label') === label);

const MODEL: PieceTypeRules[] = [
  { caseType: 'CRM_LEAD_BUY', custom: false, pieces: [
    { code: 'ID_CARD', label: 'Carte d’identité', system: true },
    { code: 'BANK_AGREEMENT', label: 'Accord de principe de la banque', system: true },
    { code: 'DOWN_PAYMENT_PROOF', label: 'Justificatif d’apport', system: true },
  ] },
  { caseType: 'CRM_LEAD_RENT', custom: true, pieces: [
    { code: 'ID_CARD', label: 'Pièce d’identité', system: true },
    { code: 'AG_1a2b3c4d5e6f', label: 'Garant', system: false },
  ] },
];

describe('PieceRulesComponent (SF-03 EX-CRM-063)', () => {
  function create(caseType = 'CRM_LEAD_BUY', over: Record<string, unknown> = {}) {
    const api = {
      rules: vi.fn(() => of(MODEL)),
      replaceRules: vi.fn((type: string, items: { code: string | null; label: string }[]) =>
        of({ caseType: type, custom: true, pieces: items.map((p, i) => ({ code: p.code ?? `AG_${i}`, label: p.label, system: !!p.code })) })),
      resetRules: vi.fn((type: string) => of({ ...MODEL[0], caseType: type })),
      ...over,
    };
    TestBed.configureTestingModule({
      imports: [PieceRulesComponent],
      providers: [
        { provide: DossierPieceApiService, useValue: api },
        { provide: AgencyAccessService, useValue: { readOnly: () => false, reason: () => '' } },
      ],
    });
    const fixture = TestBed.createComponent(PieceRulesComponent);
    fixture.componentRef.setInput('caseType', caseType);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const inputs = () => [...el.querySelectorAll<HTMLInputElement>('input[type="text"]')];
    const type = (index: number, value: string) => {
      inputs()[index].value = value;
      inputs()[index].dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    const click = (label: string) => { button(el, label)!.click(); fixture.detectChanges(); };
    return { fixture, el, api, inputs, type, click };
  }

  it('modèle d’Atlas : la liste se lit dans l’ordre, sans retour au modèle à proposer', () => {
    const { el } = create();
    expect(text(el.querySelector('h2'))).toBe('Pièces attendues');
    expect(text(el.querySelector('.pr-state'))).toBe('Modèle d’Atlas 3 pièces attendues');
    expect([...el.querySelectorAll('.pr-list li')].map(text)).toEqual(['Carte d’identité', 'Accord de principe de la banque', 'Justificatif d’apport']);
    expect(button(el, 'Revenir au modèle d’Atlas')).toBeUndefined();
  });

  it('renommer, ajouter, ordonner, retirer : la liste part telle qu’elle est à l’écran', () => {
    const { el, api, inputs, type, click } = create();
    click('Modifier la liste');
    expect(inputs().map(i => i.getAttribute('aria-label'))).toEqual(['Nom de la pièce 1', 'Nom de la pièce 2', 'Nom de la pièce 3']);
    type(0, 'CIN ou passeport');
    click('Ajouter une pièce');
    type(3, '  Attestation de travail ');
    click('Monter : Attestation de travail');
    click('Retirer de la liste : Accord de principe de la banque');
    click('Enregistrer la liste');
    expect(api.replaceRules).toHaveBeenCalledWith('CRM_LEAD_BUY', [
      { code: 'ID_CARD', label: 'CIN ou passeport' },
      { code: null, label: 'Attestation de travail' },
      { code: 'DOWN_PAYMENT_PROOF', label: 'Justificatif d’apport' },
    ]);
    expect(text(el.querySelector('.pr-state'))).toBe('Liste de l’agence 3 pièces attendues');
    expect(inputs().length).toBe(0);
  });

  it('nom vide ou en double : dit à l’écran, rien n’est envoyé', () => {
    const { el, api, type, click } = create();
    click('Modifier la liste');
    type(1, '   ');
    click('Enregistrer la liste');
    expect(text(el.querySelector('[role="alert"]'))).toBe('Chaque pièce doit avoir un nom.');
    type(1, 'carte d’identité');
    click('Enregistrer la liste');
    expect(text(el.querySelector('[role="alert"]'))).toBe('Deux pièces portent le même nom.');
    expect(api.replaceRules).not.toHaveBeenCalled();
  });

  it('la dernière pièce ne se retire pas, et la liste s’arrête à vingt pièces', () => {
    const { el, fixture, click } = create('CRM_LEAD_RENT');
    click('Modifier la liste');
    click('Retirer de la liste : Garant');
    expect(button(el, 'Retirer de la liste : Pièce d’identité')!.disabled).toBe(true);
    for (let i = 0; i < 25; i++) fixture.componentInstance.add();
    fixture.detectChanges();
    expect(fixture.componentInstance.rows()!.length).toBe(20);
    expect(button(el, 'Ajouter une pièce')!.disabled).toBe(true);
  });

  it('« Annuler » ne garde rien de la modification', () => {
    const { el, api, type, click } = create();
    click('Modifier la liste');
    type(0, 'Autre nom');
    click('Annuler');
    expect([...el.querySelectorAll('.pr-list li')].map(text)[0]).toBe('Carte d’identité');
    expect(api.replaceRules).not.toHaveBeenCalled();
  });

  it('liste de l’agence : le retour au modèle se confirme avant de partir', () => {
    const { el, api, click } = create('CRM_LEAD_RENT');
    expect(text(el.querySelector('.pr-state'))).toBe('Liste de l’agence 2 pièces attendues');
    click('Revenir au modèle d’Atlas');
    expect(api.resetRules).not.toHaveBeenCalled();
    expect(text(el.querySelector('[role="group"]'))).toContain('Aucun document n’est effacé.');
    click('Oui, revenir au modèle');
    expect(api.resetRules).toHaveBeenCalledWith('CRM_LEAD_RENT');
    expect(text(el.querySelector('.pr-state'))).toBe('Modèle d’Atlas 3 pièces attendues');
  });

  it('refus : le texte du serveur, ou qui a le droit quand le rôle ne suffit pas ; la saisie reste', () => {
    const refuse = vi.fn()
      .mockReturnValueOnce(throwError(() => ({ status: 400, error: { detail: 'Au plus 20 pièces par type de dossier.' } })))
      .mockReturnValueOnce(throwError(() => ({ status: 403 })));
    const { el, inputs, click } = create('CRM_LEAD_BUY', { replaceRules: refuse });
    click('Modifier la liste');
    click('Enregistrer la liste');
    expect(text(el.querySelector('[role="alert"]'))).toBe('Au plus 20 pièces par type de dossier.');
    click('Enregistrer la liste');
    expect(text(el.querySelector('[role="alert"]'))).toBe('Seul l’administrateur de l’agence règle les pièces attendues.');
    expect(inputs().length).toBe(3);
  });

  it('type sans pièce attendue (Prospect) : rien n’est affiché ; changer de type referme la modification', () => {
    const { fixture, el, inputs, click } = create('CRM_LEAD');
    expect(el.querySelector('h2')).toBeNull();
    fixture.componentRef.setInput('caseType', 'CRM_LEAD_BUY');
    fixture.detectChanges();
    click('Modifier la liste');
    expect(inputs().length).toBe(3);
    fixture.componentRef.setInput('caseType', 'CRM_LEAD_RENT');
    fixture.detectChanges();
    expect(inputs().length).toBe(0);
    expect(text(el.querySelector('.pr-state'))).toBe('Liste de l’agence 2 pièces attendues');
  });

  it('lecture en échec : le dire, et proposer de réessayer', () => {
    const { el } = create('CRM_LEAD_BUY', { rules: vi.fn(() => throwError(() => ({ status: 500 }))) });
    expect(text(el.querySelector('[role="alert"]'))).toBe('Les pièces attendues n’ont pas pu être chargées.');
    expect(button(el, 'Réessayer')).toBeDefined();
  });
});
