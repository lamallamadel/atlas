import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NgForm } from '@angular/forms';
import { provideRouter, Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { OwnerPasswordResetComponent } from './owner-password-reset.component';
import { OwnerApiService } from '../../services/owner-api.service';

const validForm = { invalid: false } as NgForm;

describe('OwnerPasswordResetComponent', () => {
  let fixture: ComponentFixture<OwnerPasswordResetComponent>;
  let c: OwnerPasswordResetComponent;
  let api: { startPasswordReset: ReturnType<typeof vi.fn>; completePasswordReset: ReturnType<typeof vi.fn> };

  const text = () => (fixture.nativeElement as HTMLElement).textContent ?? '';

  beforeEach(() => {
    sessionStorage.clear();
    api = {
      startPasswordReset: vi.fn().mockReturnValue(of({ status: 'CODE_SENT_IF_ACCOUNT' })),
      completePasswordReset: vi.fn().mockReturnValue(of({ status: 'PASSWORD_CHANGED' })),
    };
    TestBed.configureTestingModule({
      imports: [OwnerPasswordResetComponent],
      providers: [provideRouter([]), { provide: OwnerApiService, useValue: api }],
    });
    fixture = TestBed.createComponent(OwnerPasswordResetComponent);
    c = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => sessionStorage.clear());

  it('demande un code, puis annonce un envoi sans dire si le compte existe', () => {
    c.phone = ' 06 61 22 33 44 ';
    c.sendCode(validForm);
    fixture.detectChanges();

    expect(api.startPasswordReset).toHaveBeenCalledWith('06 61 22 33 44');
    expect(text()).toContain('Si un compte existe pour le');
  });

  it('change le mot de passe avec le code et annonce la déconnexion des autres appareils', () => {
    c.phone = '0661223344';
    c.sendCode(validForm);
    c.code = ' 123456 ';
    c.password = 'nouveau-mot-de-passe';

    c.complete(validForm);
    fixture.detectChanges();

    expect(api.completePasswordReset).toHaveBeenCalledWith({
      phone: '0661223344', code: '123456', password: 'nouveau-mot-de-passe',
    });
    expect(text()).toContain('Mot de passe changé');
    expect(text()).toContain('autres appareils');
    expect(c.password).toBe('');
  });

  it('mot de passe trop court : rien n’est envoyé', () => {
    c.phone = '0661223344';
    c.sendCode(validForm);
    c.code = '123456';
    c.password = 'court';

    c.complete(validForm);

    expect(api.completePasswordReset).not.toHaveBeenCalled();
  });

  it('refus du serveur : son message est affiché et l’étape reste', () => {
    api.completePasswordReset.mockReturnValue(throwError(() => ({
      error: { detail: 'PASSWORD_REJECTED: mot de passe refusé. Choisissez-en un autre.' },
    })));
    c.phone = '0661223344';
    c.sendCode(validForm);
    c.code = '123456';
    c.password = 'un-ancien-mot-de-passe';

    c.complete(validForm);
    fixture.detectChanges();

    expect(c.error()).toBe('mot de passe refusé. Choisissez-en un autre.');
    expect(c.step()).toBe('password');
  });

  it('« Se connecter » ramène vers l’espace propriétaire après la connexion', () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    c.login();
    expect(sessionStorage.getItem('returnUrl')).toBe('/proprietaire');
    expect(navigate).toHaveBeenCalledWith(['/login'], { queryParams: { espace: 'proprietaire' } });
  });
});
