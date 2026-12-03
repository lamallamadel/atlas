import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CalendarSyncService } from './calendar-sync.service';
import { AppointmentResponse, AppointmentStatus } from './appointment-api.service';
import { provideHttpClient, withInterceptorsFromDi } from '@angular/common/http';

describe('CalendarSyncService', () => {
  let service: CalendarSyncService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
    imports: [],
    providers: [CalendarSyncService, provideHttpClient(withInterceptorsFromDi()), provideHttpClientTesting()]
});
    service = TestBed.inject(CalendarSyncService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should generate valid iCalendar content', () => {
    const appointments: AppointmentResponse[] = [{
      id: 1,
      orgId: 'org1',
      dossierId: 100,
      startTime: '2024-01-15T10:00:00Z',
      endTime: '2024-01-15T11:00:00Z',
      location: 'Test Location',
      assignedTo: 'John Doe',
      notes: 'Test notes',
      status: AppointmentStatus.SCHEDULED,
      createdAt: '2024-01-01T00:00:00Z',
      updatedAt: '2024-01-01T00:00:00Z'
    }];

    const icsContent = service.generateICalendar(appointments);

    expect(icsContent).toContain('BEGIN:VCALENDAR');
    expect(icsContent).toContain('VERSION:2.0');
    expect(icsContent).toContain('BEGIN:VEVENT');
    expect(icsContent).toContain('UID:appointment-1@realestate-crm.com');
    expect(icsContent).toContain('SUMMARY:RDV #1 - John Doe');
    expect(icsContent).toContain('LOCATION:Test Location');
    expect(icsContent).toContain('STATUS:CONFIRMED');
    expect(icsContent).toContain('END:VEVENT');
    expect(icsContent).toContain('END:VCALENDAR');
  });
});
