import { TestBed } from '@angular/core/testing';
import { Router, UrlTree, provideRouter } from '@angular/router';
import { of, throwError, firstValueFrom, isObservable } from 'rxjs';
import { PortailService } from '../../services/portail.service';
import { PAGE_HOST, agencyDomainGuard, isAgencyDomainCandidate, resetAgencyDomainCache } from './agency-domain.guard';

describe('domaine propre d’une agence', () => {
  it('ne cherche pas d’agence en local, sur une adresse IP ou sur un hôte d’Atlas', () => {
    expect(isAgencyDomainCandidate('localhost', [])).toBe(false);
    expect(isAgencyDomainCandidate('127.0.0.1', [])).toBe(false);
    expect(isAgencyDomainCandidate('app.atlas.ma', ['atlas.ma'])).toBe(false);
    expect(isAgencyDomainCandidate('atlas.ma', ['atlas.ma'])).toBe(false);
    expect(isAgencyDomainCandidate('immo.agence-du-port.ma', ['atlas.ma'])).toBe(true);
  });

  function run(host: string, answer: ReturnType<PortailService['agencyForDomain']>) {
    resetAgencyDomainCache();
    const agencyForDomain = vi.fn().mockReturnValue(answer);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: PortailService, useValue: { agencyForDomain } },
        { provide: PAGE_HOST, useValue: host },
      ],
    });
    const result = TestBed.runInInjectionContext(() => agencyDomainGuard({} as never, {} as never));
    return { result, agencyForDomain };
  }

  it('ouvre la page de l’agence sur son domaine vérifié', async () => {
    const { result, agencyForDomain } = run('immo.agence-du-port.ma', of({ domain: 'immo.agence-du-port.ma', path: '/agences/agence-du-port-k3m9p2qa' }));
    expect(isObservable(result)).toBe(true);
    const tree = await firstValueFrom(result as never);
    expect(tree instanceof UrlTree).toBe(true);
    expect(TestBed.inject(Router).serializeUrl(tree as UrlTree)).toBe('/agences/agence-du-port-k3m9p2qa');
    expect(agencyForDomain).toHaveBeenCalledWith('immo.agence-du-port.ma');
  });

  it('garde l’accueil quand le domaine n’est celui d’aucune agence', async () => {
    const { result } = run('inconnu.example.ma', throwError(() => ({ status: 404 })));
    expect(await firstValueFrom(result as never)).toBe(true);
  });

  it('ne pose pas la question en local', () => {
    const { result, agencyForDomain } = run('localhost', of({ domain: 'x', path: '/x' }));
    expect(result).toBe(true);
    expect(agencyForDomain).not.toHaveBeenCalled();
  });
});
