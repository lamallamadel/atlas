import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { StageLabelsService } from './stage-labels.service';
import { setAgencyStageLabels, stageLabel } from '../utils/dossier-stages';

describe('StageLabelsService (SF-03 EX-CRM-048)', () => {
  let service: StageLabelsService;
  let httpMock: HttpTestingController;
  const url = (r: { url: string; params: { get(name: string): string | null } }) =>
    r.url === '/api/referentials' && r.params.get('category') === 'CASE_STATUS';

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(StageLabelsService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    setAgencyStageLabels([]);
  });

  it('lit une fois le référentiel de l’agence et en fait le libellé de tous les écrans', () => {
    service.load();
    service.load();
    httpMock.expectOne(url).flush([
      { code: 'CRM_LISTED', label: 'Bien diffusé' },
      { code: 'NEW', label: 'Nouveau (Legacy)' },
    ]);
    expect(stageLabel('CRM_LISTED')).toBe('Bien diffusé');
    expect(stageLabel('NEW')).toBe('Nouveau');
    expect(stageLabel('CRM_VISIT_DONE')).toBe('Visite effectuée');
  });

  it('garde les libellés par défaut si le référentiel ne répond pas, et réessaie au chargement suivant', () => {
    service.load();
    httpMock.expectOne(url).flush('', { status: 500, statusText: 'Erreur' });
    expect(stageLabel('CRM_LISTED')).toBe('En commercialisation');
    service.load();
    httpMock.expectOne(url).flush([]);
  });
});
