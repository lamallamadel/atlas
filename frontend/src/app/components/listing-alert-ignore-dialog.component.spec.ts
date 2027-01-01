import { TestBed } from '@angular/core/testing';
import { DIALOG_DATA, DialogRef } from '@angular/cdk/dialog';
import { ListingAlertIgnoreDialogComponent } from './listing-alert-ignore-dialog.component';

describe('ListingAlertIgnoreDialogComponent', () => {
  const ref = { close: vi.fn() };

  function create() {
    TestBed.configureTestingModule({
      imports: [ListingAlertIgnoreDialogComponent],
      providers: [
        { provide: DialogRef, useValue: ref },
        { provide: DIALOG_DATA, useValue: { title: 'Cette annonce n’a aucune photo.' } },
      ],
    });
    const fixture = TestBed.createComponent(ListingAlertIgnoreDialogComponent);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(() => ref.close.mockReset());

  it('recalls the alert and says that the reason is kept with the name', () => {
    const text: string = create().nativeElement.textContent.replace(/\s+/g, ' ');
    expect(text).toContain('Ignorer cette alerte ?');
    expect(text).toContain('Cette annonce n’a aucune photo.');
    expect(text).toContain('Le motif est gardé avec l’alerte, avec votre nom.');
  });

  it('refuses an empty reason and stays open', () => {
    const fixture = create();
    fixture.componentInstance.reason.set('   ');
    fixture.componentInstance.confirm();
    fixture.detectChanges();
    expect(ref.close).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Indiquez un motif pour ignorer cette alerte.');
  });

  it('gives back the reason without its outer spaces', () => {
    const fixture = create();
    fixture.componentInstance.reason.set('  Bien atypique, prix voulu par le propriétaire. ');
    fixture.componentInstance.confirm();
    expect(ref.close).toHaveBeenCalledWith('Bien atypique, prix voulu par le propriétaire.');
  });

  it('limits the reason to 300 characters', () => {
    const area: HTMLTextAreaElement = create().nativeElement.querySelector('textarea');
    expect(area.getAttribute('maxlength')).toBe('300');
  });
});
