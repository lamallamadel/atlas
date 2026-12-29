import { DialogRef } from '@angular/cdk/dialog';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NEVER, of, throwError } from 'rxjs';
import { OwnerApiService } from '../../services/owner-api.service';
import { OwnerDeleteAccountDialogComponent } from './owner-delete-account-dialog.component';

describe('OwnerDeleteAccountDialogComponent', () => {
  let fixture: ComponentFixture<OwnerDeleteAccountDialogComponent>;
  const ref = { close: vi.fn() };
  const api = { startAccountDeletion: vi.fn(), deleteAccount: vi.fn() };
  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  beforeEach(async () => {
    vi.clearAllMocks();
    api.startAccountDeletion.mockReturnValue(of({ phone: '+212 •• •• 35' }));
    await TestBed.configureTestingModule({
      imports: [OwnerDeleteAccountDialogComponent],
      providers: [{ provide: DialogRef, useValue: ref }, { provide: OwnerApiService, useValue: api }],
    }).compileComponents();
    fixture = TestBed.createComponent(OwnerDeleteAccountDialogComponent);
    fixture.detectChanges();
  });

  it('dit ce qui part et ce qui reste, puis supprime avec le code', () => {
    expect(text()).toContain('sans retour possible');
    expect(text()).toContain('vos mandats terminés');
    expect(text()).not.toContain('Supprimer définitivement');

    fixture.componentInstance.sendCode();
    fixture.detectChanges();
    expect(text()).toContain('envoyé au +212 •• •• 35');

    fixture.componentInstance.confirm();
    expect(api.deleteAccount).not.toHaveBeenCalled();
    api.deleteAccount.mockReturnValue(of(undefined));
    fixture.componentInstance.code.set(' 123456 ');
    fixture.componentInstance.confirm();
    expect(api.deleteAccount).toHaveBeenCalledWith('123456');
    expect(ref.close).toHaveBeenCalledWith(true);
  });

  it('donne la raison du refus et ne demande pas de code', () => {
    api.startAccountDeletion.mockReturnValue(
      throwError(() => ({ error: { detail: "ACCOUNT_HAS_MANDATE: terminez d'abord vos mandats en cours." } })));
    fixture.componentInstance.sendCode();
    fixture.detectChanges();
    expect(text()).toContain("erminez d'abord vos mandats en cours");
    expect(fixture.componentInstance.phone()).toBeNull();
  });

  it('permet un nouveau code quand la suppression échoue', () => {
    fixture.componentInstance.sendCode();
    fixture.componentInstance.code.set('123456');
    api.deleteAccount.mockReturnValue(throwError(() => ({ status: 502 })));
    fixture.componentInstance.confirm();
    fixture.detectChanges();
    expect(text()).toContain("La suppression n'a pas abouti");
    const again = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
      .find(b => b.textContent!.includes('Recevoir un nouveau code'))!;
    again.click();
    expect(api.startAccountDeletion).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.code()).toBe('');
    expect(fixture.componentInstance.error()).toBeNull();
  });

  it("n'envoie qu'une suppression sur un double clic", () => {
    api.deleteAccount.mockReturnValue(NEVER);
    fixture.componentInstance.code.set('123456');
    fixture.componentInstance.confirm();
    fixture.componentInstance.confirm();
    expect(api.deleteAccount).toHaveBeenCalledTimes(1);
  });
});
