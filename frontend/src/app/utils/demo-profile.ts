import { DemoProfile } from '../services/platform-api.service';

/** Profils du formulaire de démo de la vitrine (pages/vitrine/demo). */
export const ACTOR_LABELS: Record<string, string> = {
  agence: 'Agence',
  promoteur: 'Promoteur',
  agent: 'Agent indépendant',
  reseau: 'Réseau d\'agences',
  autre: 'Autre',
};

/** Niveaux proposés dans le formulaire de démo. */
const PLAN_LABELS: Record<string, string> = {
  essentiel: 'Essentiel',
  agence: 'Agence',
  premium: 'Premium',
  reseau: 'Réseau',
};

/**
 * Le profil saisi dans une demande de démo, une ligne par réponse donnée (SF-04, EX-DEM-004) :
 * ce qui n'a pas été répondu n'apparaît pas.
 */
export function demoProfileLines(profile: DemoProfile | null | undefined): { label: string; value: string }[] {
  if (!profile) return [];
  const lines: { label: string; value: string }[] = [];
  const add = (label: string, value: string | undefined | null) => {
    if (value && value.trim()) lines.push({ label, value: value.trim() });
  };
  add('Ville', profile.city);
  add('Profil', profile.actorType ? ACTOR_LABELS[profile.actorType] ?? profile.actorType : null);
  add('Équipe', profile.teamSize ? `${profile.teamSize} personnes` : null);
  add('Annonces', profile.listingVolume);
  add('Offre souhaitée', profile.desiredPlan ? PLAN_LABELS[profile.desiredPlan] ?? profile.desiredPlan : null);
  add('Besoins', (profile.needs ?? []).filter(n => n && n.trim()).join(', '));
  return lines;
}
