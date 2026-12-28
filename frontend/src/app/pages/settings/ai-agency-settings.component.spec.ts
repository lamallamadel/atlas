import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { AiSettingsApiService, AiSettingsView } from '../../services/ai-settings-api.service';
import { AiAgencySettingsComponent } from './ai-agency-settings.component';

const off: AiSettingsView = {
  generative: false, available: false, region: 'STANDARD', europeConfigured: false, files: false,
  fields: [{ code: 'NOTES', group: 'Échanges', label: 'Notes de l’agent', allowed: true }, { code: 'PRICE', group: 'Biens', label: 'Prix', allowed: true }],
  annex: null, annexVersion: '2027-01', editable: true,
};
const annex = { version: '2027-01', acceptedAt: '2026-12-28T10:00:00', acceptedBy: 'u' };

describe('AiAgencySettingsComponent', () => {
  const api = { get: vi.fn(), save: vi.fn(), switchOff: vi.fn() };

  function create(view: AiSettingsView) {
    Object.values(api).forEach((f) => f.mockReset());
    api.get.mockReturnValue(of(view));
    TestBed.configureTestingModule({ imports: [AiAgencySettingsComponent], providers: [{ provide: AiSettingsApiService, useValue: api }] });
    const fixture = TestBed.createComponent(AiAgencySettingsComponent);
    fixture.detectChanges();
    return { fixture, cmp: fixture.componentInstance, text: () => (fixture.nativeElement as HTMLElement).textContent ?? '' };
  }

  it('n’allume rien sans l’accord à l’annexe', () => {
    const { cmp, fixture, text } = create(off);
    cmp.save();
    fixture.detectChanges();
    expect(api.save).not.toHaveBeenCalled();
    expect(text()).toContain('Acceptez l’annexe IA');
  });

  it('allume avec l’accord et les champs décochés', () => {
    const { cmp, fixture, text } = create(off);
    api.save.mockReturnValue(of({ ...off, generative: true, available: true, annex }));
    cmp.accepted = true;
    cmp.allow('NOTES', false);
    cmp.save();
    fixture.detectChanges();
    expect(api.save).toHaveBeenCalledWith({ generative: true, region: 'STANDARD', files: false, acceptAnnex: true, fieldsOff: ['NOTES'] });
    expect(text()).toContain('Allumée');
    expect(text()).not.toContain('J’accepte l’annexe');
  });

  it('coupe l’IA', () => {
    const { cmp, fixture, text } = create({ ...off, generative: true, available: true, annex });
    api.switchOff.mockReturnValue(of({ ...off, annex }));
    cmp.switchOff();
    fixture.detectChanges();
    expect(text()).toContain('L’IA est coupée');
  });

  it('dit que l’Europe attend un fournisseur', () => {
    const { text } = create({ ...off, generative: true, region: 'EUROPE', annex });
    expect(text()).toContain('l’IA reste arrêtée');
  });

  it('sans texte publié, l’IA ne s’allume pas', () => {
    const { text } = create({ ...off, annexVersion: '' });
    expect(text()).toContain('pas encore publié');
  });

  it('le manager lit seulement', () => {
    const { text } = create({ ...off, editable: false });
    expect(text()).toContain('Seul l’administrateur');
    expect(text()).not.toContain('Allumer l’IA');
  });

  it('traduit un refus du serveur', () => {
    const { cmp, fixture, text } = create({ ...off, generative: true, available: true, annex });
    api.save.mockReturnValue(throwError(() => ({ error: { detail: 'AI_ANNEX_NOT_PUBLISHED' } })));
    cmp.save();
    fixture.detectChanges();
    expect(text()).toContain('n’est pas encore publié');
  });
});
