import { escapeHtml } from './escape-html';

/**
 * Texte d'une réponse de l'assistant en HTML sûr : tout est échappé, puis seuls le gras, les
 * listes à puces et les liens vers des pages Atlas (`/pro/…`) sont rendus. Un autre lien reste du
 * texte : une adresse venue d'une donnée ne devient jamais un lien cliquable.
 */
export function assistantHtml(text: string): string {
  const lines = escapeHtml(text).split('\n');
  const out: string[] = [];
  let list = false;
  for (const raw of lines) {
    const bullet = /^\s*[-•]\s+(.*)$/.exec(raw);
    if (bullet && !list) { out.push('<ul>'); list = true; }
    if (!bullet && list) { out.push('</ul>'); list = false; }
    const line = inline(bullet ? bullet[1] : raw);
    if (bullet) out.push(`<li>${line}</li>`);
    else if (line.trim()) out.push(`<p>${line}</p>`);
  }
  if (list) out.push('</ul>');
  return out.join('');
}

function inline(s: string): string {
  return s
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/\[([^\]]+)\]\((\/pro\/[A-Za-z0-9_\-/?=&;.]*)\)/g, '<a href="$2">$1</a>');
}

/** Page Atlas que l'assistant peut prendre comme contexte, d'après l'adresse. */
export function assistantPageOf(url: string): { type: 'dossier' | 'annonce'; id: number } | null {
  const path = url.split(/[?#]/)[0];
  const m = /^\/pro\/(dossiers|annonces)\/(\d+)$/.exec(path);
  if (!m) return null;
  return { type: m[1] === 'dossiers' ? 'dossier' : 'annonce', id: Number(m[2]) };
}
