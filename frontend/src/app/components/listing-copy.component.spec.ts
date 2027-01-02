import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { AnnonceApiService } from '../services/annonce-api.service';
import { ListingCopyComponent } from './listing-copy.component';

describe('Textes par portail', () => {
  it('ne remplace le texte qu’après application explicite sur la même annonce', () => {
    const copy = { title: 'Appartement', description: 'Deux chambres' };
    const api = { portalText: vi.fn(() => of(copy)), update: vi.fn(() => of({})) };
    TestBed.configureTestingModule({providers: [{provide: AnnonceApiService, useValue: api}]});
    const fixture = TestBed.createComponent(ListingCopyComponent);
    const cmp = fixture.componentInstance;
    fixture.componentRef.setInput('listing', {id: 42, title: 'Original'});
    cmp.suggest('AVITO', 'fr');
    expect(cmp.draft()?.title).toBe(copy.title);
    cmp.reset();
    cmp.apply();
    cmp.suggest('AVITO', 'fr');
    fixture.componentRef.setInput('listing', {id: 43});
    cmp.apply();
    expect(api.update).not.toHaveBeenCalled();
    cmp.suggest('AVITO', 'fr');
    cmp.apply();
    expect(api.update).toHaveBeenCalledExactlyOnceWith(43, copy);
    expect(cmp.draft()).toBeNull();
  });

  it('dit pourquoi une proposition au chiffre inventé est écartée', () => {
    const api = { portalText: vi.fn(() => throwError(() => ({ error: { detail: 'COPY_NUMBERS: chiffre absent' } }))), update: vi.fn() };
    TestBed.configureTestingModule({providers: [{provide: AnnonceApiService, useValue: api}]});
    const fixture = TestBed.createComponent(ListingCopyComponent);
    fixture.componentRef.setInput('listing', {id: 42, title: 'Original'});
    fixture.componentInstance.suggest('AVITO', 'fr');
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role=alert]').textContent).toContain('un chiffre absent de l’annonce');
    expect(fixture.componentInstance.draft()).toBeNull();
  });
});
