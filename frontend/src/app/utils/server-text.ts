/** Textes par défaut du serveur, en anglais : ils ne disent rien à l'utilisateur. */
const GENERIC = /^(Request failed|Invalid request body|Validation failed|An unexpected error|Failed to )/i;

/** Ce qu'un refus du serveur dit à l'écran : sans son code (« OTP_INVALID: »), sinon `fallback`. */
export function serverText(detail: unknown, fallback: string): string {
  if (typeof detail !== 'string' || GENERIC.test(detail.trim())) return fallback;
  const text = detail.replace(/^[A-Z][A-Z0-9_]+:\s*/, '').trim();
  return text ? text.charAt(0).toUpperCase() + text.slice(1) : fallback;
}
