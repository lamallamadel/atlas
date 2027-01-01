import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { WorkflowRulesComponent } from './workflow-rules.component';
import { WorkflowApiService, WorkflowDefinition } from '../../services/workflow-api.service';
import { DossierPieceApiService } from '../../services/dossier-piece-api.service';
import { FeatureService } from '../../services/feature.service';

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
    runSimulation: vi.fn(() => of({ id: 1, resultJson: { moves: [
      { toState: 'CRM_QUALIFIED', toName: 'Qualifié', allowed: true, reasons: [], actions: ['Tâche « Proposer des biens », à faire sous 2 jours'] },
      { toState: 'CRM_VISIT_PLANNED', toName: 'Visite prévue', allowed: false, reasons: ['Réservé aux managers et à l’administrateur.'], actions: [] },
    ] } })),
    ...over,
  };
  TestBed.configureTestingModule({ imports: [WorkflowRulesComponent], providers: [provideRouter([]), { provide: WorkflowApiService, useValue: api },
    // Les pièces attendues ont leurs propres tests (piece-rules.component.spec.ts).
    { provide: DossierPieceApiService, useValue: { rules: () => of([]) } },
    // Le seuil du taux d'effort a les siens (effort-threshold-rule.component.spec.ts) : module éteint ici.
    { provide: FeatureService, useValue: { ready: signal(true), load: () => undefined, isEnabled: () => false } }] });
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
    button(el, 'Liste').click();
    fixture.detectChanges();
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
    button(el, 'Liste').click();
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

  it('draws the rules as a graph: one box per status, one arrow per move, placed by funnel step', () => {
    const { el, fixture } = setup([draft()]);
    button(el, 'Modifier le brouillon').click();
    fixture.detectChanges();
    const nodes = Array.from(el.querySelectorAll('.wg-node')) as HTMLElement[];
    expect(nodes.map((n) => text(n.querySelector('.wg-name')))).toEqual(['Nouveau', 'Qualifié', 'Visite prévue', 'Perdu']);
    expect(el.querySelectorAll('path.wg-arrow').length).toBe(3);
    expect(nodes.every((n) => n.style.left && n.style.top)).toBe(true);
    expect(text(nodes[0])).toContain('Départ');
    expect(text(nodes[3])).toContain('Perdu');
    expect(text(el)).not.toMatch(/CRM_/);
  });

  it('adds a move from the graph, sets a task and a client e-mail on it, and saves positions and actions', async () => {
    const { el, fixture, api } = setup([draft()]);
    button(el, 'Modifier le brouillon').click();
    fixture.detectChanges();
    const node = (name: string) => Array.from(el.querySelectorAll('.wg-node')).find((n) => text(n.querySelector('.wg-name')) === name) as HTMLElement;
    const press = (n: HTMLElement, key: string) => { n.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true })); fixture.detectChanges(); };

    press(node('Nouveau'), 'ArrowRight');
    expect(text(el)).toContain('Changements non enregistrés');
    press(node('Nouveau'), 'Enter');
    button(el, 'Ajouter un passage').click();
    fixture.detectChanges();
    expect(text(el.querySelector('[role="status"]'))).toContain('Choisissez le statut d’arrivée du passage depuis « Nouveau »');
    press(node('Perdu'), 'Enter');
    const panel = el.querySelector('section[aria-label="Passage Nouveau → Perdu"]') as HTMLElement;
    expect(panel).toBeTruthy();

    button(panel, 'Ajouter une tâche').click();
    fixture.detectChanges();
    const title = panel.querySelector('input[name="taskTitle0"]') as HTMLInputElement;
    title.value = 'Appeler pour comprendre';
    title.dispatchEvent(new Event('input'));
    const due = panel.querySelector('input[name="taskDue0"]') as HTMLInputElement;
    due.value = '2';
    due.dispatchEvent(new Event('input'));
    button(panel, 'Ajouter un e-mail au client').click();
    fixture.detectChanges();
    const mail = panel.querySelector('textarea[name="mailText1"]') as HTMLTextAreaElement;
    mail.value = 'Bonjour {prenom}, merci pour votre confiance.';
    mail.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    // Tant que ce n'est pas enregistré, l'essai est bloqué.
    const test = button(el, 'Tester');
    expect(test.disabled || test.getAttribute('aria-disabled') === 'true').toBe(true);
    button(el, 'Enregistrer le brouillon').click();
    fixture.detectChanges();
    const sent = api.updateWorkflow.mock.calls[0][1] as WorkflowDefinition;
    const lost = sent.transitionsJson.find((t) => t.fromState === 'CRM_NEW' && t.toState === 'CRM_CLOSED_LOST')!;
    expect(lost.requiredFields).toContain('lossReason');
    expect(lost.actionsJson).toEqual([
      { type: 'CREATE_TASK', title: 'Appeler pour comprendre', dueInDays: 2, assignTo: 'DOSSIER_AGENT' },
      { type: 'SEND_EMAIL', subject: '', text: 'Bonjour {prenom}, merci pour votre confiance.' },
    ]);
    const start = sent.statesJson.find((s) => s.stateCode === 'CRM_NEW')!;
    expect(start.positionX).toBe(24 + 10);
    expect(sent.statesJson.every((s) => typeof s.positionY === 'number')).toBe(true);
  });

  it('tests the saved draft: role and filled facts sent, allowed and blocked moves with their reasons', () => {
    const { el, fixture, api } = setup([draft()]);
    button(el, 'Modifier le brouillon').click();
    fixture.detectChanges();
    const role = el.querySelector('select[name="testRole"]') as HTMLSelectElement;
    role.value = 'MANAGER';
    role.dispatchEvent(new Event('change'));
    const fact = Array.from(el.querySelectorAll('label')).find((l) => text(l) === 'E-mail du client')!.querySelector('input') as HTMLInputElement;
    fact.click();
    fixture.detectChanges();
    button(el, 'Tester').click();
    fixture.detectChanges();
    expect(api.runSimulation).toHaveBeenCalledWith(expect.objectContaining({
      workflowDefinitionId: 40, currentState: 'CRM_NEW', role: 'MANAGER', testDataJson: { leadPhone: true, leadEmail: true },
    }));
    const rows = Array.from(el.querySelectorAll('ul[aria-label="Résultat de l’essai"] li')).map((li) =>
      Array.from(li.children).map((c) => text(c)).join(' | '));
    expect(rows[0]).toBe('Permis | → Qualifié | Ensuite : Tâche « Proposer des biens », à faire sous 2 jours');
    expect(rows[1]).toBe('Bloqué | → Visite prévue | Réservé aux managers et à l’administrateur.');
  });

  it('refuses a move leaving a final status', () => {
    const { el, fixture } = setup([draft()]);
    button(el, 'Modifier le brouillon').click();
    fixture.detectChanges();
    const lost = Array.from(el.querySelectorAll('.wg-node')).find((n) => text(n.querySelector('.wg-name')) === 'Perdu') as HTMLElement;
    lost.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
    fixture.detectChanges();
    expect(text(el.querySelector('aside'))).toContain('Statut de fin : aucun passage n’en part.');
    expect(Array.from(el.querySelectorAll('button')).some((b) => text(b) === 'Ajouter un passage')).toBe(false);
  });
});
