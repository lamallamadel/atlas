import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivityTimelineComponent } from './activity-timeline.component';
import { CommonTestingModule } from '../testing/common-testing.module';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';
import { AuthService } from '../services/auth.service';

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
});
