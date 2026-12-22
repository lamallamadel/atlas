import { Subject, of } from 'rxjs';
import { AssistantSuggestionState } from './assistant-suggestion';
import { AssistantApiService } from './assistant-api.service';

describe('AssistantSuggestionState', () => {
  let suggest: ReturnType<typeof vi.fn>;
  let state: AssistantSuggestionState;

  beforeEach(() => {
    vi.useFakeTimers();
    suggest = vi.fn().mockReturnValue(of('ossier de '));
    state = new AssistantSuggestionState({ suggest } as unknown as AssistantApiService, 300);
  });
  afterEach(() => vi.useRealTimers());

  it('demande la suite après la pause, et une seule fois pour une saisie rapide', () => {
    state.update('Rés');
    state.update('Résu');
    state.update('Résume le d');
    expect(suggest).not.toHaveBeenCalled();
    vi.advanceTimersByTime(300);
    expect(suggest).toHaveBeenCalledTimes(1);
    expect(suggest).toHaveBeenCalledWith('Résume le d', null);
    expect(state.completion()).toBe('ossier de ');
  });

  it('Tab ajoute la suite au texte pour lequel elle a été donnée, pas à un autre', () => {
    state.update('Résume le d');
    vi.advanceTimersByTime(300);
    expect(state.accept('Autre chose')).toBeNull();
    expect(state.accept('Résume le d')).toBe('Résume le dossier de ');
    expect(state.completion()).toBe('');
  });

  it('taper la suite proposée la garde sans nouvel appel ; s’en écarter l’efface', () => {
    state.update('Résume le d');
    vi.advanceTimersByTime(300);
    state.update('Résume le do');
    expect(state.completion()).toBe('ssier de ');
    expect(state.accept('Résume le do')).toBe('Résume le dossier de ');
    state.update('Résume le dx');
    expect(state.completion()).toBe('');
    expect(suggest).toHaveBeenCalledTimes(1);
  });

  it('rien sous 3 caractères ni sur plusieurs lignes ; une réponse arrivée trop tard est ignorée', () => {
    state.update('Ré');
    state.update('ligne\nautre');
    vi.advanceTimersByTime(300);
    expect(suggest).not.toHaveBeenCalled();

    const late = new Subject<string | null>();
    suggest.mockReturnValue(late);
    state.update('Quels clients');
    vi.advanceTimersByTime(300);
    state.update('Quels clients x');
    late.next(' relancer ?');
    expect(state.completion()).toBe('');
  });
});
