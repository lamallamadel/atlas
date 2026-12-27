import { Pipe, PipeTransform, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { TeamApiService, TeamMember } from '../services/team-api.service';

const KEYCLOAK_ID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

/**
 * Auteur d'une action, enregistré par son identifiant : son nom d'après l'équipe. Un compte
 * désactivé ou un annuaire indisponible ne laisse jamais voir l'identifiant ; un auteur déjà
 * lisible (« Équipe Atlas », « Clé d'API … ») est rendu tel quel.
 */
export function memberName(id: string | null | undefined, members: readonly TeamMember[]): string {
  const v = (id ?? '').trim();
  const known = members.find((m) => m.userId === v)?.name;
  if (known) return known;
  if (v === 'system' || v === 'anonymousUser') return 'Atlas';
  return !v || KEYCLOAK_ID.test(v) ? 'un membre de l’agence' : v;
}

/** `{{ id | memberName | async }}` */
@Pipe({ name: 'memberName', standalone: true })
export class MemberNamePipe implements PipeTransform {
  private readonly team = inject(TeamApiService);

  transform(id: string | null | undefined): Observable<string> {
    return this.team.members().pipe(
      catchError(() => of([] as TeamMember[])),
      map((members) => memberName(id, members)),
    );
  }
}
