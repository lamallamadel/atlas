import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { ValidationsComponent } from './validations.component';
import { StatusApprovalApiService, StatusChangeRequestView } from '../../services/status-approval-api.service';
import { DossierStatusCardComponent } from '../../components/dossier-status-card.component';
import { DossierApiService, DossierResponse } from '../../services/dossier-api.service';
import { AuthService } from '../../services/auth.service';
import { NavigationService } from '../../layout/navigation';
import { TeamApiService } from '../../services/team-api.service';

const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();
const req = (over: Partial<StatusChangeRequestView> = {}): StatusChangeRequestView => ({
  id: 7, dossierId: 30, dossierName: 'Samira B.', fromCode: 'CRM_NEW', fromName: 'Nouveau', toCode: 'CRM_QUALIFIED', toName: 'Qualifié',
  status: 'PENDING', requestedBy: 'agent-1', reason: null, lossReason: null, wonReason: null, createdAt: '2026-12-09T10:00:00',
  decidedBy: null, decidedAt: null, decisionNote: null, ...over,
});
function button(el: HTMLElement, label: string): HTMLButtonElement {
  const b = Array.from(el.querySelectorAll('button')).find((x) => text(x) === label);
  if (!b) throw new Error(`« ${label} » absent : ${Array.from(el.querySelectorAll('button')).map((x) => text(x)).join(' | ')}`);
  return b as HTMLButtonElement;
}

describe('Passages à valider (manager)', () => {
  it('lists pending requests with names, approves one with a note and rejects another', async () => {
    const nav = { loadValidationsCount: vi.fn() };
    const api = {
      list: vi.fn(() => of([req(), req({ id: 8, dossierName: 'Karim T.' })])),
      approve: vi.fn(() => of(req({ status: 'APPROVED' }))),
      reject: vi.fn(() => of(req({ id: 8, status: 'REJECTED' }))),
    };
    TestBed.configureTestingModule({ imports: [ValidationsComponent], providers: [
      provideRouter([]),
      { provide: StatusApprovalApiService, useValue: api },
      { provide: NavigationService, useValue: nav },
      { provide: TeamApiService, useValue: { members: () => of([{ userId: 'agent-1', name: 'Amine Agent' }]) } },
    ] });
    const fixture = TestBed.createComponent(ValidationsComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(api.list).toHaveBeenCalledWith({ status: 'PENDING' });
    const rows = Array.from(el.querySelectorAll('.va-row')) as HTMLElement[];
    expect(text(rows[0])).toContain('Samira B.');
    expect(text(rows[0])).toContain('Nouveau → Qualifié');
    expect(text(rows[0])).toContain('En attente');
    expect(text(rows[0])).toContain('Demandé par Amine Agent le');
    expect(text(el)).not.toMatch(/CRM_/);

    const note = rows[0].querySelector('input[name="note7"]') as HTMLInputElement;
    note.value = 'OK, budget vérifié';
    note.dispatchEvent(new Event('input'));
    button(rows[0], 'Valider').click();
    expect(api.approve).toHaveBeenCalledWith(7, 'OK, budget vérifié');
    button(rows[1], 'Refuser').click();
    expect(api.reject).toHaveBeenCalledWith(8, undefined);
    expect(nav.loadValidationsCount).toHaveBeenCalledTimes(2);
  });
});

describe('Carte statut : passage soumis à validation', () => {
  const dossier = { id: 30, status: 'NEW', statusCode: 'CRM_NEW' } as unknown as DossierResponse;
  function setup(opts: { manager: boolean; pending?: StatusChangeRequestView[] }) {
    const api = {
      transitions: vi.fn(() => of({ caseType: 'CRM_LEAD_BUY', statusCode: 'CRM_NEW', statusLabel: 'Nouveau', stage: 'OPEN', transitions: [
        { statusCode: 'CRM_QUALIFIED', label: 'Qualifié', stage: 'OPEN', requires: [], reasons: [], needsApproval: !opts.manager },
      ] })),
      changeStatus: vi.fn(() => of(req())),
      getById: vi.fn(() => of({ ...dossier, statusCode: 'CRM_QUALIFIED' })),
    };
    const approvals = {
      list: vi.fn(() => of(opts.pending ?? [])),
      approve: vi.fn(() => of(req({ status: 'APPROVED' }))),
      reject: vi.fn(() => of(req({ status: 'REJECTED' }))),
      cancel: vi.fn(() => of(req({ status: 'CANCELLED' }))),
    };
    const auth = { hasRole: (r: string) => (opts.manager ? r === 'MANAGER' : r === 'AGENT'), getUserId: () => (opts.manager ? 'manager-1' : 'agent-1') };
    TestBed.configureTestingModule({
      imports: [DossierStatusCardComponent],
      providers: [{ provide: DossierApiService, useValue: api }, { provide: StatusApprovalApiService, useValue: approvals }, { provide: AuthService, useValue: auth }],
    });
    const fixture = TestBed.createComponent(DossierStatusCardComponent);
    fixture.componentRef.setInput('dossier', dossier);
    fixture.detectChanges();
    return { fixture, api, approvals, el: fixture.nativeElement as HTMLElement };
  }

  it('tells the agent the move needs a manager, then shows the pending request and lets them withdraw it', () => {
    const { fixture, api, approvals, el } = setup({ manager: false });
    expect(text(el)).toContain('validé par un manager avant de s’appliquer');
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    button(el, 'Qualifié').click();
    fixture.detectChanges();
    expect(api.changeStatus).toHaveBeenCalledWith(30, { statusCode: 'CRM_QUALIFIED' });
    expect(changed).not.toHaveBeenCalled();
    expect(text(el.querySelector('[role="status"]'))).toContain('Passage vers « Qualifié » en attente de la validation d’un manager.');
    expect(Array.from(el.querySelectorAll('button')).some((b) => text(b) === 'Valider le passage')).toBe(false);
    button(el, 'Retirer ma demande').click();
    expect(approvals.cancel).toHaveBeenCalledWith(7);
  });

  it('lets a manager approve the pending request from the dossier, then reloads it', () => {
    const { fixture, approvals, api, el } = setup({ manager: true, pending: [req()] });
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);
    button(el, 'Valider le passage').click();
    expect(approvals.approve).toHaveBeenCalledWith(7, '');
    expect(api.getById).toHaveBeenCalledWith(30);
    expect(changed).toHaveBeenCalledWith(expect.objectContaining({ statusCode: 'CRM_QUALIFIED' }));
  });

  it('shows why a decision failed (the dossier moved meanwhile)', () => {
    const { approvals, el, fixture } = setup({ manager: true, pending: [req()] });
    approvals.approve.mockReturnValueOnce(throwError(() => ({ error: { detail: 'APPROVAL_STALE: le dossier a changé de statut depuis la demande.' } })));
    button(el, 'Valider le passage').click();
    fixture.detectChanges();
    expect(approvals.list).toHaveBeenCalledTimes(2);
  });
});
