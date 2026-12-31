import { TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AgencyAccessService } from '../../services/agency-access.service';
import { DossierApiService, DossierResponse } from '../../services/dossier-api.service';
import { DossierTypeChoiceComponent } from './dossier-type-choice.component';

const text = (el: HTMLElement) => el.textContent!.replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => b.textContent!.includes(label));

describe('DossierTypeChoiceComponent (SF-03 EX-CRM-057)', () => {
  function create(specifyCaseType = vi.fn(), readOnly = false) {
    TestBed.configureTestingModule({
      imports: [DossierTypeChoiceComponent],
      providers: [
        { provide: DossierApiService, useValue: { specifyCaseType } },
        { provide: AgencyAccessService, useValue: { readOnly: () => readOnly, reason: () => 'Abonnement en lecture seule' } },
      ],
    });
    const fixture = TestBed.createComponent(DossierTypeChoiceComponent);
    const changed: DossierResponse[] = [];
    fixture.componentInstance.changed.subscribe(d => changed.push(d));
    fixture.componentRef.setInput('dossierId', 12);
    fixture.componentRef.setInput('clientName', 'Salma Bennani');
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, changed, specifyCaseType };
  }

  it('propose Achat et Location, jamais un mandat, et renvoie vers un dossier de mandat pour un bien confié', () => {
    const { el } = create();
    expect(el.querySelector('h2')!.textContent).toBe('Projet à préciser');
    expect(text(el)).toContain('Salma Bennani cherche-t-il à acheter, à louer, ou veut-il confier un bien ?');
    const choices = [...el.querySelectorAll('[role="group"] button')].map(b => [...b.querySelectorAll('.tc-choice__text > span')].map(x => x.textContent));
    expect(choices).toEqual([['Achat', 'Acquéreur'], ['Location', 'Locataire']]);
    expect(text(el)).toContain('Créez un dossier de mandat');
  });

  it('rien n’est envoyé avant la confirmation ; « Annuler » revient aux choix', () => {
    const { fixture, el, specifyCaseType } = create();
    button(el, 'Location')!.click();
    fixture.detectChanges();
    expect(text(el)).toContain('Le dossier devient un dossier Location, à la même étape. Ce choix ne se modifie plus ensuite.');
    expect(specifyCaseType).not.toHaveBeenCalled();
    button(el, 'Annuler')!.click();
    fixture.detectChanges();
    expect(button(el, 'Achat')).toBeDefined();
    expect(specifyCaseType).not.toHaveBeenCalled();
  });

  it('confirmé : le type est envoyé une seule fois et le dossier mis à jour est rendu à la fiche', () => {
    const answer = new Subject<DossierResponse>();
    const { fixture, el, changed, specifyCaseType } = create(vi.fn().mockReturnValue(answer));
    button(el, 'Achat')!.click();
    fixture.detectChanges();
    button(el, 'Confirmer : Achat')!.click();
    fixture.componentInstance.confirm();
    expect(specifyCaseType).toHaveBeenCalledTimes(1);
    expect(specifyCaseType).toHaveBeenCalledWith(12, 'CRM_LEAD_BUY');
    const updated = { id: 12, caseType: 'CRM_LEAD_BUY' } as DossierResponse;
    answer.next(updated);
    expect(changed).toEqual([updated]);
  });

  it('refus du serveur : son texte est montré, le choix reste ouvert', () => {
    const refused = vi.fn().mockReturnValue(throwError(() => ({ status: 409, error: { detail: 'Un dossier clôturé ne change plus de type.' } })));
    const { fixture, el, changed } = create(refused);
    button(el, 'Location')!.click();
    fixture.detectChanges();
    button(el, 'Confirmer : Location')!.click();
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')!.textContent).toBe('Un dossier clôturé ne change plus de type.');
    expect(changed).toEqual([]);
    expect(button(el, 'Confirmer : Location')).toBeDefined();
  });

  it('erreur sans texte utile : message de repli', () => {
    const { fixture, el } = create(vi.fn().mockReturnValue(throwError(() => ({ status: 500, error: { detail: 'An unexpected error occurred' } }))));
    button(el, 'Achat')!.click();
    fixture.detectChanges();
    button(el, 'Confirmer : Achat')!.click();
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')!.textContent).toBe('Le type n’a pas pu être précisé. Réessayez dans un instant.');
  });

  it('agence en lecture seule : le choix est arrêté avant tout envoi', () => {
    const { fixture, el, specifyCaseType } = create(vi.fn().mockReturnValue(of({})), true);
    button(el, 'Achat')!.click();
    fixture.detectChanges();
    expect(text(el)).not.toContain('Le dossier devient');
    expect(specifyCaseType).not.toHaveBeenCalled();
  });
});
