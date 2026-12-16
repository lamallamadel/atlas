import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivityTimelineComponent } from './activity-timeline.component';
import { CommonTestingModule } from '../testing/common-testing.module';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';
import { AuthService } from '../services/auth.service';
import { HttpTestingController } from '@angular/common/http/testing';

describe('ActivityTimelineComponent', () => {
  let component: ActivityTimelineComponent;
  let fixture: ComponentFixture<ActivityTimelineComponent>;
  const auth = { getUserId: () => 'agent-a', getUserRoles: () => ['AGENT'], hasRole: (r: string) => r === 'AGENT' };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        CommonTestingModule, 
        BrowserAnimationsModule,
        ActivityTimelineComponent
      ],
      providers: [{ provide: AuthService, useValue: auth }]
    }).compileComponents();

    fixture = TestBed.createComponent(ActivityTimelineComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('dossierId', 123);
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  // Lot T4 : l'API refuse qu'un collègue modifie la note d'un autre ; le menu ne la propose pas.
  it('ne propose Modifier / Supprimer que sur ses propres notes (agent)', () => {
    const note = (createdBy: string) => ({ createdBy } as never);
    expect(component.canEdit(note('agent-a'))).toBe(true);
    expect(component.canEdit(note('agent-b'))).toBe(false);
  });

  describe('par jour, par famille, avec la note sur place', () => {
    let http: HttpTestingController;
    const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
    const day = (back: number) => { const d = new Date(); d.setDate(d.getDate() - back); d.setHours(10, 0, 0, 0); return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 19); };
    const row = (id: number, type: string, content: string, back: number, visibility = 'INTERNAL') =>
      ({ id, type, content, dossierId: 123, visibility, createdAt: day(back), createdBy: 'agent-a', createdByName: 'Yassine Alaoui' });

    beforeEach(() => {
      http = TestBed.inject(HttpTestingController);
      http.expectOne(r => r.url === '/api/v1/activities').flush({ content: [
        row(1, 'STATUS_CHANGE', 'Status changed from CRM_NEW to CRM_QUALIFYING', 0),
        row(2, 'CALL_LOGGED', 'Appel sortant : joint. Cherche un 3 pièces.', 1),
      ] });
      fixture.componentRef.setInput('received', [{ id: 8, content: 'Bonjour, avec parking.', at: day(0), channelLabel: 'WhatsApp' }]);
      fixture.componentRef.setInput('clientName', 'Mounir Chaoui');
      fixture.detectChanges();
    });

    it('lit en français, jour par jour, messages reçus compris', () => {
      const days = [...(fixture.nativeElement as HTMLElement).querySelectorAll('.tl-day')].map(d => d.textContent);
      expect(days).toEqual(['Aujourd’hui', 'Hier']);
      expect(text()).toContain('Étape : Nouveau → En qualification');
      expect(text()).toContain('Message WhatsApp reçu');
      expect(text()).toContain('Bonjour, avec parking.');
      expect(text()).not.toContain('CRM_');
    });

    it('filtre par famille', () => {
      component.category.set('call');
      fixture.detectChanges();
      expect(text()).toContain('Appel sortant : joint');
      expect(text()).not.toContain('Bonjour, avec parking.');
      component.category.set('visit');
      fixture.detectChanges();
      expect(text()).toContain('Rien de ce type dans ce dossier.');
    });

    it('ajoute une note interne par défaut, en haut du fil', () => {
      component.noteText.set('  Préfère un étage élevé. ');
      component.addNote();
      const req = http.expectOne('/api/v1/activities');
      expect(req.request.body).toEqual({ type: 'NOTE', content: 'Préfère un étage élevé.', dossierId: 123, visibility: 'INTERNAL' });
      req.flush(row(9, 'NOTE', 'Préfère un étage élevé.', 0));
      fixture.detectChanges();
      expect(text()).toContain('Préfère un étage élevé.');
      expect(component.noteText()).toBe('');
    });
  });
});
