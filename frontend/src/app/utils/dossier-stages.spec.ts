import { afterEach, describe, expect, it } from 'vitest';
import { setAgencyStageLabels, stageLabel } from './dossier-stages';
import { statusLabel } from './activity-view';

describe('dossier-stages (SF-03 EX-CRM-048)', () => {
  afterEach(() => setAgencyStageLabels([]));

  it('écrit par défaut les libellés que le serveur crée pour chaque agence (décision D11)', () => {
    expect(['CRM_LISTED', 'CRM_VISIT_DONE', 'CRM_MANDATE_PENDING', 'APPOINTMENT', 'QUALIFYING'].map(stageLabel))
      .toEqual(['En commercialisation', 'Visite effectuée', 'Mandat à signer', 'Rendez-vous', 'En qualification']);
  });

  it('EX-CRM-076 : nomme les étapes du mandat de location avant que le référentiel ait répondu', () => {
    expect(['CRM_APPLICATION_RECEIVED', 'CRM_APPLICATION_COMPLETE', 'CRM_LANDLORD_APPROVED', 'CRM_LEASE_SIGNED'].map(stageLabel))
      .toEqual(['Candidature reçue', 'Dossier complet', 'Accord du bailleur', 'Bail signé']);
  });

  it('CA-CRM-14 : le journal d’activité écrit le même mot que le référentiel de l’agence', () => {
    expect(statusLabel('CRM_LISTED')).toBe('En commercialisation');
    setAgencyStageLabels([{ code: 'CRM_LISTED', label: 'Bien diffusé' }]);
    expect(stageLabel('CRM_LISTED')).toBe('Bien diffusé');
    expect(statusLabel('CRM_LISTED')).toBe('Bien diffusé');
  });

  it('n’affiche jamais la mention technique « (Legacy) » ni un libellé vide', () => {
    setAgencyStageLabels([{ code: 'APPOINTMENT', label: 'Rendez-vous (Legacy)' }, { code: 'CRM_NEW', label: '  ' }, { code: 'WON', label: null }]);
    expect(['APPOINTMENT', 'CRM_NEW', 'WON'].map(stageLabel)).toEqual(['Rendez-vous', 'Nouveau', 'Gagné']);
  });

  it('rend le code d’une étape que ni l’agence ni l’écran ne connaissent', () => {
    expect(stageLabel('CRM_AUTRE')).toBe('CRM_AUTRE');
  });
});
