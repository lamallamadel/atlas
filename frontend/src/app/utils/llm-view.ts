import type { LlmProviderKind, LlmProviderView } from '../services/llm-provider-api.service';

export const LLM_PROVIDER_OPTIONS: { value: LlmProviderKind; label: string; description: string }[] = [
  { value: 'ANTHROPIC', label: 'Anthropic (Claude)', description: 'Votre clé de l’API Anthropic.' },
  { value: 'OPENAI', label: 'OpenAI', description: 'Votre clé de l’API OpenAI.' },
  { value: 'CEREBRAS', label: 'Cerebras', description: 'Votre clé de l’API Cerebras. Les réponses sont très rapides.' },
  { value: 'MISTRAL', label: 'Mistral (Europe)', description: 'Votre clé de l’API Mistral, à son adresse européenne. Ne lit pas les PDF.' },
  {
    value: 'OPENAI_COMPATIBLE',
    label: 'Service compatible OpenAI',
    description: 'Un hébergeur qui parle le même protocole, à une adresse https que vous indiquez.',
  },
];

/** Exemple affiché dans le champ « Modèle » ; vide si Atlas n'en connaît pas pour ce service. */
const MODEL_EXAMPLES: Partial<Record<LlmProviderKind, string>> = {
  ANTHROPIC: 'ex : claude-sonnet-5-6',
  MISTRAL: 'ex : mistral-large-latest',
  CEREBRAS: 'ex : qwen-3.8-27b',
};

export function modelExample(kind: LlmProviderKind): string {
  return MODEL_EXAMPLES[kind] ?? '';
}

/** Codes renvoyés par le serveur (`ResponseStatusException`) → message en français. */
const ERROR_MESSAGES: Record<string, string> = {
  LLM_KEY_REQUIRED: 'Collez la clé d’API.',
  LLM_MODEL_REQUIRED: 'Indiquez le modèle à utiliser.',
  LLM_BASE_URL_REQUIRED: 'Indiquez l’adresse du service.',
  LLM_BASE_URL_REFUSED: 'Adresse refusée : il faut une adresse https publique.',
  LLM_KEY_INVALID: 'Cette clé contient un caractère invalide, parfois invisible. Recopiez-la depuis le site du fournisseur.',
  LLM_KEY_REFUSED: 'Le fournisseur a refusé cette clé.',
  LLM_MODEL_REFUSED: 'Le fournisseur ne connaît pas ce modèle.',
  LLM_MODEL_UNSUITABLE: 'Ce modèle ne convient pas : Atlas a besoin de réponses structurées et d’outils.',
  LLM_HOST_UNKNOWN: 'Adresse introuvable. Vérifiez-la.',
  LLM_TRANSFER_REQUIRED: 'Acceptez l’envoi des données à ce fournisseur pour enregistrer.',
  LLM_CREDIT_EXHAUSTED: 'Ce compte n’a plus de crédit chez le fournisseur.',
  LLM_UNREACHABLE: 'Atlas n’arrive pas à joindre le fournisseur : la connexion a échoué avant l’essai de la clé. Rien n’a été enregistré, réessayez dans un instant.',
  LLM_UNAVAILABLE: 'Le fournisseur est en panne ou trop lent. Rien n’a été enregistré, réessayez plus tard.',
  LLM_EUROPE_PROVIDER: 'La région Europe n’accepte que Mistral.',
  LLM_NOT_SELECTED: 'Aucun fournisseur n’est choisi.',
};

const FALLBACK = 'Enregistrement impossible. Votre configuration précédente est conservée.';

/** Lit le code de l'erreur serveur dans `detail` et le traduit ; inconnu → message générique. */
export function llmErrorMessage(err: unknown): string {
  const detail = (err as { error?: { detail?: unknown } })?.error?.detail;
  if (typeof detail !== 'string') return FALLBACK;
  const code = Object.keys(ERROR_MESSAGES).find((k) => detail.includes(k));
  return code ? ERROR_MESSAGES[code] : FALLBACK;
}

/** Une clé collée avec espaces ou retours à la ligne est nettoyée avant test et envoi. */
export function cleanApiKey(raw: string): string {
  return raw.replace(/\s+/g, '');
}

export function providerLabel(kind: LlmProviderKind): string {
  return LLM_PROVIDER_OPTIONS.find((o) => o.value === kind)?.label ?? kind;
}

/** Ce qui sert Atlas IA aujourd'hui, dit sans jargon. */
export function currentSourceLabel(view: LlmProviderView | null): string {
  if (!view) return 'Atlas (défaut)';
  return view.ownedByAgency ? 'Votre clé' : 'Atlas (défaut)';
}
