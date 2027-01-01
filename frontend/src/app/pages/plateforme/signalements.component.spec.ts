import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { SignalementsComponent } from './signalements.component';
import { ReportedListing } from '../../services/platform-api.service';

const URL = '/api/v1/admin/reported-listings';
const AGENCY: ReportedListing = {
  annonceId: 7, title: 'Studio Malabata', city: 'Tanger', price: 900000, status: 'PUBLISHED', orgId: 'AG-A', organizationName: 'Agence A',
  privateOwner: false, heldAt: null, holdMessage: null,
  reports: [{
    id: 1, reasonCode: 'REPORT_FRAUD', comment: 'Prix trop beau', reporterEmail: 'v@x.ma', status: 'CLOSED', resolution: 'DISMISSED',
    resolutionComment: null, closedByAtlas: false, closedAt: '2026-12-14T10:00:00', createdAt: '2026-12-13T10:00:00',
  }],
};
const OWNER: ReportedListing = {
  ...AGENCY, annonceId: 8, title: 'Villa Achakar', organizationName: 'Nadia I.', privateOwner: true,
  reports: [{ ...AGENCY.reports[0], id: 2, status: 'OPEN', resolution: null, closedAt: null }],
};

describe('SignalementsComponent', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [SignalementsComponent], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  function create(rows: ReportedListing[]) {
    const fixture = TestBed.createComponent(SignalementsComponent);
    fixture.detectChanges();
    const req = http.expectOne((r) => r.url === URL);
    expect(req.request.params.get('view')).toBe('OPEN');
    req.flush({ content: rows, totalElements: rows.length, totalPages: 1, number: 0 });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return {
      cmp: fixture.componentInstance,
      text: () => { fixture.detectChanges(); return el.textContent!.replace(/\s+/g, ' '); },
      buttons: () => { fixture.detectChanges(); return [...el.querySelectorAll('button')].map((b) => b.textContent!.trim()); },
    };
  }

  it('laisse l’agence écarter ses signalements, et propose de suspendre', () => {
    const { text, buttons } = create([AGENCY]);
    expect(text()).toContain('Arnaque ou annonce suspecte');
    expect(text()).toContain('« Prix trop beau »');
    expect(text()).toContain('Écarté par l’agence');
    expect(buttons()).toContain('Suspendre l’annonce');
    expect(buttons()).not.toContain('Écarter');
  });

  // SF-33, EX-AGT-114 : le modérateur lit d'où vient chaque signalement, jamais la conversation.
  it('dit si le signalement vient de la conversation avec l’assistant ou de la fiche', () => {
    const { text } = create([{
      ...OWNER,
      reports: [
        { ...OWNER.reports[0], id: 3, origin: 'ASSISTANT', comment: null },
        { ...OWNER.reports[0], id: 4, origin: 'LISTING', comment: null },
        // Réponse d'avant la colonne : sans origine, le signalement vient de la fiche.
        { ...OWNER.reports[0], id: 5, comment: null },
      ],
    }]);
    expect(text().match(/Venu de la conversation/g)).toHaveLength(1);
    expect(text().match(/Venu de la fiche/g)).toHaveLength(2);
  });

  it('écarte les signalements d’un particulier avec un motif, puis retire la carte', () => {
    const { cmp, text, buttons } = create([OWNER]);
    expect(buttons()).toContain('Écarter');
    cmp.start(OWNER, 'dismiss');
    cmp.confirm(OWNER);
    expect(text()).toContain('3 caractères au moins');
    cmp.reason = ' Annonce contrôlée ';
    cmp.confirm(OWNER);
    const req = http.expectOne(`${URL}/8/dismiss`);
    expect(req.request.body).toEqual({ reason: 'Annonce contrôlée' });
    req.flush({ ...OWNER, reports: [{ ...OWNER.reports[0], status: 'CLOSED', resolution: 'DISMISSED', closedByAtlas: true }] });
    expect(cmp.rows()).toEqual([]);
  });

  it('prévient que le message de suspension est lu par l’annonceur', () => {
    const { cmp, text } = create([AGENCY]);
    cmp.start(AGENCY, 'suspend');
    expect(text()).toContain('Message à l’agence');
    cmp.reason = 'Bien inexistant';
    cmp.confirm(AGENCY);
    http.expectOne(`${URL}/7/suspend`).flush({ detail: 'LISTING_ALREADY_HELD: cette annonce est déjà suspendue par Atlas.' }, { status: 409, statusText: 'x' });
    expect(text()).toContain('cette annonce est déjà suspendue par Atlas.');
    expect(cmp.rows()).toHaveLength(1);
  });

  it('propose seulement de lever une suspension d’Atlas', () => {
    const { text, buttons } = create([{ ...AGENCY, status: 'SUSPENDED', heldAt: '2026-12-14T10:00:00', holdMessage: 'Bien inexistant' }]);
    expect(text()).toContain('Suspendue par Atlas');
    expect(text()).toContain('Bien inexistant');
    expect(buttons()).toContain('Lever la suspension');
    expect(buttons()).not.toContain('Suspendre l’annonce');
  });

  it('dit quand il n’y a rien à traiter', () => {
    expect(create([]).text()).toContain('Aucun signalement');
  });
});
