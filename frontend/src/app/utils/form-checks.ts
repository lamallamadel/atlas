/** Contrôles communs aux formulaires d'agence (SF-26) ; le serveur refait les siens. */
export const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]{2,}$/;

export type FieldErrors<K extends string> = Partial<Record<K, string>>;

/** Message de chaque champ vide, plus les e-mails mal formés. */
export function missingFields<K extends string>(
  form: Readonly<Record<K, unknown>>,
  messages: Partial<Record<K, string>>,
  emails: readonly K[] = [],
): FieldErrors<K> {
  const errors: FieldErrors<K> = {};
  for (const key of Object.keys(messages) as K[]) {
    const value = String(form[key] ?? '').trim();
    if (!value || (emails.includes(key) && !EMAIL.test(value))) errors[key] = messages[key];
  }
  return errors;
}
