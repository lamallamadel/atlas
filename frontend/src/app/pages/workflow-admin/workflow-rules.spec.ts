import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { WorkflowRulesComponent } from './workflow-rules.component';
import { WorkflowApiService, WorkflowDefinition } from '../../services/workflow-api.service';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

function draft(over: Partial<WorkflowDefinition> = {}): WorkflowDefinition {
  return {
    id: 40, name: 'Règles de l’agence', caseType: 'CRM_LEAD_BUY', version: 1, isActive: false, isPublished: false,
    initialState: 'CRM_NEW', finalStates: 'CRM_CLOSED_WON,CRM_CLOSED_LOST',
    statesJson: [
      { stateCode: 'CRM_NEW', stateName: 'Nouveau', stage: 'OPEN', isInitial: true, isFinal: false },
      { stateCode: 'CRM_QUALIFIED', stateName: 'Qualifié', stage: 'OPEN', isInitial: false, isFinal: false },
      { stateCode: 'CRM_VISIT_PLANNED', stateName: 'Visite prévue', stage: 'OPEN', isInitial: false, isFinal: false },
      { stateCode: 'CRM_CLOSED_LOST', stateName: 'Perdu', stage: 'LOST', isInitial: false, isFinal: true },
    ],
    transitionsJson: [
      { fromState: 'CRM_NEW', toState: 'CRM_QUALIFIED', requiredFields: [], allowedRoles: [], isActive: true },
      { fromState: 'CRM_NEW', toState: 'CRM_VISIT_PLANNED', requiredFields: [], allowedRoles: [], isActive: true },
      { fromState: 'CRM_QUALIFIED', toState: 'CRM_CLOSED_LOST', requiredFields: ['lossReason'], allowedRoles: [], isActive: true },
    ],
    ...over,
  };
}

function setup(versions: WorkflowDefinition[] = [], over: Record<string, unknown> = {}) {
  const api = {
    listWorkflows: vi.fn(() => of({ content: versions, totalElements: versions.length })),
    draftFromStandard: vi.fn(() => of(draft())),
    updateWorkflow: vi.fn((_id: number, body: WorkflowDefinition) => of(body)),
    publishWorkflow: vi.fn(() => of(draft({ isPublished: true }))),
    activateWorkflow: vi.fn(() => of(draft({ isPublished: true, isActive: true }))),
    backToStandard: vi.fn(() => of(draft({ isPublished: true, isActive: false }))),
    deleteWorkflow: vi.fn(() => of(undefined)),
    ...over,
  };
  TestBed.configureTestingModule({ imports: [WorkflowRulesComponent], providers: [provideRouter([]), { provide: WorkflowApiService, useValue: api }] });
  const fixture = TestBed.createComponent(WorkflowRulesComponent);
  fixture.detectChanges();
  return { fixture, api, el: fixture.nativeElement as HTMLElement };
}

function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}
function box(el: HTMLElement, label: string): HTMLInputElement {
  const l = Array.from(el.querySelectorAll('input[type="checkbox"]')).find((i) => i.getAttribute('aria-label') === label);
  if (!l) throw new Error(`case « ${label} » absente`);
  return l as HTMLInputElement;
}

describe('Règles et modèles — règles des dossiers', () => {
  it('says the standard rules apply, then copies them into a draft to edit', () => {
    const { el, fixture, api } = setup();
    expect(api.listWorkflows).toHaveBeenCalledWith('CRM_LEAD_BUY', undefined, undefined, 0, 50);
    expect(text(el)).toContain('Les règles standard d’Atlas s’appliquent');
    button(el, 'Personnaliser les règles').click();
    fixture.detectChanges();
    expect(api.draftFromStandard).toHaveBeenCalledWith('CRM_LEAD_BUY');
    // Libellés des statuts, jamais les codes.
    expect(text(el)).toContain('Nouveau → Visite prévue');
    expect(text(el)).not.toMatch(/CRM_/);
    expect(box(el, 'Nouveau → Qualifié').checked).toBe(true);
    expect(box(el, 'Qualifié → Nouveau').checked).toBe(false);
  });

  it('saves a removed move and a manager-only move, then publishes and activates', () => {
    const { el, fixture, api } = setup([draft()]);
    button(el, 'Modifier le brouillon').click();
    fixture.detectChanges();
    box(el, 'Nouveau → Visite prévue').click();
    fixture.detectChanges();
    const select = el.querySelector('select[aria-label="Qui peut faire Nouveau → Qualifié"]') as HTMLSelectElement;
    select.value = 'MANAGERS';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    button(el, 'Enregistrer le brouillon').click();

    const sent = api.updateWorkflow.mock.calls[0][1] as WorkflowDefinition;
    const moves = sent.transitionsJson.map((t) => `${t.fromState}>${t.toState}`);
    expect(moves).not.toContain('CRM_NEW>CRM_VISIT_PLANNED');
    expect(sent.transitionsJson.find((t) => t.toState === 'CRM_QUALIFIED')!.allowedRoles).toEqual(['MANAGER', 'ADMIN', 'SUPER_ADMIN']);
    // Une exigence posée par Atlas (raison de perte) reste.
    expect(sent.transitionsJson.find((t) => t.toState === 'CRM_CLOSED_LOST')!.requiredFields).toContain('lossReason');

    fixture.detectChanges();
    button(el, 'Publier').click();
    fixture.detectChanges();
    expect(api.publishWorkflow).toHaveBeenCalledWith(40);
    button(el, 'Activer pour l’agence').click();
    expect(api.activateWorkflow).toHaveBeenCalledWith(40);
  });

  it('shows why an activation is refused', () => {
    const refusal = new HttpErrorResponse({ status: 409, error: { detail: 'WORKFLOW_STRANDS_DOSSIERS: des dossiers ouverts sont dans des statuts que ce workflow retire : CRM_QUALIFIED.' } });
    const { el, fixture } = setup([draft({ isPublished: true })], { activateWorkflow: vi.fn(() => throwError(() => refusal)) });
    button(el, 'Activer pour l’agence').click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="alert"]'))).toContain('des dossiers ouverts sont dans des statuts que ce workflow retire');
  });

  it('goes back to the standard rules after asking', () => {
    const { el, fixture, api } = setup([draft({ isPublished: true, isActive: true })]);
    expect(text(el)).toContain('Les règles de l’agence s’appliquent (version 1)');
    button(el, 'Revenir aux règles standard').click();
    fixture.detectChanges();
    expect(api.backToStandard).not.toHaveBeenCalled();
    button(el, 'Oui, revenir au standard').click();
    expect(api.backToStandard).toHaveBeenCalledWith(40);
  });
});
