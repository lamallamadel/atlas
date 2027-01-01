import { ANALYTICS, KPI } from './report-view.fixtures';
import { formatDelay, formatRate, newDossiersSeries, reportSections, stageLabel } from './report-view';

const NB = '\u00a0';

describe('report-view', () => {
  it('nomme les étapes en français', () => {
    expect(['NEW', 'QUALIFYING', 'QUALIFIED', 'APPOINTMENT', 'WON', 'LOST'].map(stageLabel))
      .toEqual(['Nouveau', 'En qualification', 'Qualifié', 'Rendez-vous', 'Gagné', 'Perdu']);
  });

  it('ne donne pas de taux sous cinq dossiers', () => {
    expect(formatRate(1, 4)).toBe('—');
    expect(formatRate(1, 8)).toBe(`12,5${NB}%`);
  });

  it('écrit un délai lisible, et un tiret quand il n’est pas mesuré', () => {
    expect(formatDelay(null)).toBe('—');
    expect(formatDelay(0.5)).toBe(`30${NB}min`);
    expect(formatDelay(2.5)).toBe(`2,5${NB}h`);
    expect(formatDelay(72)).toBe(`3${NB}j`);
  });

  it('compte zéro les jours sans dossier, par mois au-delà de trois mois', () => {
    expect(newDossiersSeries(KPI.dossierCreationTimeSeries, '2026-12-01', '2026-12-04').map(p => p.value)).toEqual([2, 0, 1, 0]);
    const months = newDossiersSeries(KPI.dossierCreationTimeSeries, '2026-01-31', '2026-12-04');
    expect(months.length).toBe(12);
    expect(months[11].value).toBe(3);
  });

  it('prépare les mêmes tableaux français pour le CSV et le PDF, sans revenu', () => {
    const sections = reportSections(KPI, ANALYTICS);
    expect(sections.map(s => s.title)).toEqual(['Chiffres clés', 'Dossiers par étape', 'Dossiers par agent', 'Origine des dossiers']);
    expect(sections[0].rows).toContainEqual(['Délai moyen d’un gain', '—']);
    expect(sections[2].rows[1]).toEqual(['Sans agent', '2', '0', '—', '—']);
    expect(sections[3].rows[0]).toEqual(['Portail Atlas', '7', `70${NB}%`, `28,6${NB}%`]);
    expect(JSON.stringify(sections)).not.toMatch(/Revenue|Rate|€|UNKNOWN/);
  });
});
