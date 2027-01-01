import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { DsToastService } from '../../design-system';
import { AgencyAccessService } from '../../services/agency-access.service';
import { DossierFinanceApiService } from '../../services/dossier-finance-api.service';
import { FeatureService } from '../../services/feature.service';
import { EffortThresholdRuleComponent } from './effort-threshold-rule.component';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const button = (el: HTMLElement, label: string) =>
  [...el.querySelectorAll<HTMLButtonElement>('button')].find(b => text(b) === label);

describe('EffortThresholdRuleComponent (SF-03 EX-CRM-066)', () => {
  function create(caseType = 'CRM_LEAD_RENT', opts: { enabled?: boolean; update?: unknown } = {}) {
    const api = {
      settings: vi.fn(() => of({ effortThresholdPercent: 33 })),
      updateSettings: opts.update ?? vi.fn((n: number) => of({ effortThresholdPercent: n })),
    };
    const toast = { success: vi.fn() };
    TestBed.configureTestingModule({
      imports: [EffortThresholdRuleComponent],
      providers: [
        { provide: DossierFinanceApiService, useValue: api },
        { provide: FeatureService, useValue: { ready: signal(true), load: vi.fn(), isEnabled: () => opts.enabled ?? true } },
        { provide: DsToastService, useValue: toast },
        { provide: AgencyAccessService, useValue: { readOnly: () => false, reason: () => '' } },
      ],
    });
    const fixture = TestBed.createComponent(EffortThresholdRuleComponent);
    fixture.componentRef.setInput('caseType', caseType);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const type = (value: string) => {
      const input = el.querySelector<HTMLInputElement>('input')!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    return { fixture, el, api, toast, type };
  }

  it('location : le seuil enregistré est proposé, sous son libellé', () => {
    const { el } = create();
    expect(text(el.querySelector('h2'))).toBe('Solvabilité du locataire');
    expect(text(el.querySelector('label'))).toBe('Seuil du taux d’effort (%)');
    expect(el.querySelector<HTMLInputElement>('input')!.value).toBe('33');
    expect(button(el, 'Enregistrer le seuil')!.disabled).toBe(true);
  });

  it('un seuil entre 10 et 60 est enregistré et confirmé', () => {
    const { el, api, toast, type } = create();
    type('40');
    button(el, 'Enregistrer le seuil')!.click();
    expect(api.updateSettings).toHaveBeenCalledWith(40);
    expect(toast.success).toHaveBeenCalledWith('Seuil du taux d’effort enregistré');
  });

  it.each(['9', '61', '33,5', 'abc'])('« %s » : rien ne part, l’erreur dit la plage acceptée', value => {
    const { fixture, el, api, type } = create();
    type(value);
    button(el, 'Enregistrer le seuil')!.click();
    fixture.detectChanges();
    expect(api.updateSettings).not.toHaveBeenCalled();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Le seuil est un nombre entier entre 10 et 60 %.');
  });

  it('refus du serveur : le message est montré', () => {
    const update = vi.fn(() => throwError(() => ({ error: { detail: 'Le seuil du taux d\'effort se règle entre 10 et 60 %.' } })));
    const { fixture, el, type } = create('CRM_LEAD_RENT', { update });
    type('40');
    button(el, 'Enregistrer le seuil')!.click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toBe('Le seuil du taux d\'effort se règle entre 10 et 60 %.');
  });

  it('autre type que la location, ou module éteint : aucun réglage, aucun appel', () => {
    const buy = create('CRM_LEAD_BUY');
    expect(buy.api.settings).not.toHaveBeenCalled();
    expect(buy.el.querySelector('ds-card')).toBeNull();
    expect(buy.el.style.display).toBe('none');
    TestBed.resetTestingModule();
    const off = create('CRM_LEAD_RENT', { enabled: false });
    expect(off.api.settings).not.toHaveBeenCalled();
    expect(off.el.querySelector('ds-card')).toBeNull();
  });
});
