import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { DsToastService } from './ds-toast.service';

describe('DsToastService — avis de lecture seule', () => {
  let toasts: DsToastService;
  const messages = async () => (await firstValueFrom(toasts.activeToasts)).map(t => t.message);

  beforeEach(() => {
    TestBed.configureTestingModule({});
    toasts = TestBed.inject(DsToastService);
  });

  // Trouvé par le parcours 9 (lot T3) : une action bloquée affichait l'avis global ET l'erreur de
  // l'écran (« Changement impossible : votre agence est en lecture seule… »), deux fois le même fait.
  it('remplace l’erreur de l’écran par un seul avis pour l’action bloquée', async () => {
    toasts.blocked('Agence en lecture seule.');
    toasts.error('Changement impossible : votre agence est en lecture seule.');
    toasts.warning('Modification impossible. Réessayez.');
    expect(await messages()).toEqual(['Agence en lecture seule.']);
  });

  it('n’empile pas l’avis quand plusieurs écritures sont refusées d’affilée', async () => {
    toasts.blocked('Agence en lecture seule.');
    toasts.blocked('Agence en lecture seule.');
    expect(await messages()).toEqual(['Agence en lecture seule.']);
  });

  it('laisse passer les erreurs une fois l’action passée', async () => {
    vi.useFakeTimers();
    try {
      toasts.blocked('Agence en lecture seule.');
      vi.advanceTimersByTime(3000);
      toasts.error('Autre erreur');
      expect(await messages()).toContain('Autre erreur');
    } finally {
      vi.useRealTimers();
    }
  });
});
