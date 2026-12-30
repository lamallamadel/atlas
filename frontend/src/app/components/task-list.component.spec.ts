import { of } from 'rxjs';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TaskListComponent } from './task-list.component';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { BrowserAnimationsModule } from '@angular/platform-browser/animations';
import { TaskCardComponent } from './task-card.component';
import { OAuthService } from 'angular-oauth2-oidc';
import {
  provideHttpClient,
  withInterceptorsFromDi} from '@angular/common/http';
import { TaskApiService } from '../services/task-api.service';
import { AuthService } from '../services/auth.service';

describe('TaskListComponent', () => {
  let component: TaskListComponent;
  let fixture: ComponentFixture<TaskListComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [
        BrowserAnimationsModule,
        TaskListComponent,
        TaskCardComponent],
      providers: [
        {
          provide: TaskApiService,
          useValue: { list: () => of({ content: [], totalElements: 0 }) }},
        { provide: AuthService, useValue: { getUserId: () => '' } },
        {
          provide: OAuthService,
          useValue: {
            initCodeFlow: (): void => {},
            loadDiscoveryDocumentAndTryLogin: (): void => {},
            hasValidAccessToken: (): boolean => false,
            configure: (): void => {},
            setStorage: (): void => {},
            logOut: (): void => {},
            getAccessToken: (): string => ''}},
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting()]}).compileComponents();

    fixture = TestBed.createComponent(TaskListComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('une case de la semaine ouvre une nouvelle tâche, pas une modification', () => {
    const open = vi.spyOn((component as any).dialog, 'open').mockReturnValue({ closed: of(undefined) } as any);
    component.onWeekGridCellClick({ date: new Date(2027, 0, 4), hour: 16 } as any);
    expect((open.mock.calls[0][1] as any).data).toEqual({ dueDate: '2027-01-04T16:00:00' });
  });
});
