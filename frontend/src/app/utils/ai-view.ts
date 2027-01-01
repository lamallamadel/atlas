import type { DsBadgeStatus } from '../design-system';
import type { EvidenceLevel } from '../services/dossier-matching-api.service';

/** Solidité d'un critère lu dans les échanges, dite à l'agent. */
export const EVIDENCE_LEVELS: Record<EvidenceLevel, { label: string; badge: DsBadgeStatus }> = {
  VERIFIED: { label: 'Vérifié', badge: 'success' },
  LIKELY: { label: 'Probable', badge: 'info' },
  POSSIBLE: { label: 'Possible', badge: 'warning' },
};

const FUNCTIONS: Record<string, string> = {
  ASSISTANT: 'Atlas IA', SUGGESTION: 'Suggestion au clavier', CRITERIA: 'Lecture des critères', REPLY: 'Lecture des réponses',
  PITCH: 'Messages de proposition', CLAUSES: 'Clauses du compromis', PHOTOS: 'Photos', DESCRIPTION: 'Description d’annonce',
  ESTIMATE: 'Argumentaire d’estimation',
};

export function aiFunctionLabel(code: string): string {
  return FUNCTIONS[code] ?? code;
}

const ERRORS: Record<string, string> = {
  AI_ANNEX_NOT_PUBLISHED: 'Le texte de l’annexe IA n’est pas encore publié : l’IA ne peut pas être allumée.',
  AI_ANNEX_REQUIRED: 'Acceptez l’annexe IA pour allumer l’IA.',
  ADMIN_ONLY: 'Seul l’administrateur de l’agence peut changer ces réglages.',
};

export function aiSettingsError(err: unknown): string {
  const detail = String((err as { error?: { detail?: unknown } })?.error?.detail ?? '');
  const code = Object.keys(ERRORS).find((k) => detail.includes(k));
  return code ? ERRORS[code] : 'Les réglages n’ont pas pu être enregistrés. Réessayez.';
}
