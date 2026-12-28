import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ListingActivityComponent, requestText } from './listing-activity.component';
import { AnnonceApiService, ListingActivity } from '../services/annonce-api.service';

const full: ListingActivity = {
  visits: [{ appointmentId: 1, dossierId: 4, clientName: 'Mounir Chaoui', startTime: '2099-01-12T15:00:00' }],
  requests: [{ dossierId: 8, clientName: 'Leïla Amrani', message: "[Demande d'information]\nE-mail : l@example.ma\nLibre en janvier ?", createdAt: '2026-12-15T18:40:00' }],
  mandate: { id: 3, ownerName: 'Hassan Berrada', mandateType: 'EXCLUSIVE', status: 'MANDATE_ACTIVE', endsAt: '2027-05-12T00:00:00', commissionKind: 'PERCENT', commissionValue: 2.5, commissionPayer: 'SELLER' },
};

describe('ListingActivityComponent', () => {
  const activity = vi.fn();
  const render = (part: 'buyers' | 'mandate' = 'buyers') => {
    TestBed.configureTestingModule({ imports: [ListingActivityComponent], providers: [provideRouter([]), { provide: AnnonceApiService, useValue: { activity } }] });
    const f = TestBed.createComponent(ListingActivityComponent);
    f.componentRef.setInput('annonceId', 7);
    f.componentRef.setInput('part', part);
    f.detectChanges();
    f.detectChanges();
    return (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ').trim();
  };

  it('lists the coming visits and the portal requests, without the contact details', () => {
    activity.mockReturnValue(of(full));
    const text = render();
    expect(text).toContain('le 12 janvier à 15 h');
    expect(text).toContain('Mounir Chaoui');
    expect(text).toContain("Demande d'information : Libre en janvier ?");
    expect(text).not.toContain('l@example.ma');
  });

  it('gives only the time of a colleague’s visit', () => {
    activity.mockReturnValue(of({ ...full, visits: [{ startTime: '2099-01-12T15:00:00' }] }));
    expect(render()).toContain('Visite d’un collègue');
  });

  it('changes the price only when the agent accepts it', () => {
    const answerPriceHint = vi.fn(() => of(undefined));
    activity.mockReturnValue(of({ ...full, priceHint: { direction: 'UP', price: 100000, suggested: 102000 } }));
    TestBed.configureTestingModule({ imports: [ListingActivityComponent], providers: [
      provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AnnonceApiService, useValue: { activity, answerPriceHint } }] });
    const f = TestBed.createComponent(ListingActivityComponent);
    const changed = vi.fn();
    f.componentInstance.priceChanged.subscribe(changed);
    f.componentRef.setInput('annonceId', 7);
    f.detectChanges();
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const buttons = () => Array.from(el.querySelectorAll('button')).map((b) => b.textContent!.replace(/\s+/g, ' ').trim());
    expect(buttons()).toEqual(expect.arrayContaining(['Passer à 102 000 MAD', 'Ignorer']));
    expect(answerPriceHint).not.toHaveBeenCalled();
    Array.from(el.querySelectorAll('button')).find((b) => b.textContent!.includes('Passer à'))!.click();
    f.detectChanges();
    expect(answerPriceHint).toHaveBeenCalledWith(7, 102000);
    expect(changed).toHaveBeenCalledTimes(1);
    expect(el.textContent).not.toContain('Prix à revoir');
  });

  it('shows the owner and the mandate, and nothing when there is none', () => {
    activity.mockReturnValue(of(full));
    const text = render('mandate');
    expect(text).toContain('Hassan Berrada');
    expect(text).toContain('Exclusif, actif');
    expect(text).toContain('2,5 %');
    TestBed.resetTestingModule();
    activity.mockReturnValue(of({ visits: [], requests: [], mandate: null }));
    expect(render('mandate')).toBe('');
  });

  it('says so when there is nothing, or when it fails', () => {
    activity.mockReturnValue(of({ visits: [], requests: [], mandate: null }));
    expect(render()).toContain('Aucune demande pour ce bien');
    TestBed.resetTestingModule();
    activity.mockReturnValue(throwError(() => new Error('500')));
    expect(render()).toContain('n’ont pas pu être chargées');
  });

  it('reads a request note', () => {
    expect(requestText('[Demande de visite]')).toBe('Demande de visite');
    expect(requestText(undefined)).toBe('');
  });
});
