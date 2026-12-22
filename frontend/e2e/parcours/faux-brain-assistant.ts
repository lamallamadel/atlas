import * as http from 'http';

/**
 * Faux modèle de l'assistant Atlas IA pour le parcours 26 (port 8095, voir
 * application-e2e-h2-mock.yml). À une question, il demande l'outil `chercher_dossiers` avec le nom
 * cité entre guillemets ; au résultat de l'outil, il répond avec un lien vers le premier dossier
 * trouvé. Il garde chaque tour reçu, pour vérifier ce qu'Atlas lui envoie. Le vrai tour est testé
 * dans brain/tests/test_assistant.py.
 */
interface Turn {
  messages: { role: string; text?: string; content?: string }[];
  tools: { name: string }[];
  context: Record<string, string>;
}
export interface FauxAssistant { turns: Turn[]; close: () => Promise<void> }

export async function fauxBrainAssistant(port = 8095): Promise<FauxAssistant> {
  const turns: Turn[] = [];
  const server = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => (body += c));
    req.on('end', () => {
      const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      if (req.headers['x-api-key'] !== 'change-me-in-production') return json(401, { detail: 'clé' });
      if (req.url !== '/api/assistant/turn') return json(404, {});
      const turn = JSON.parse(body) as Turn;
      turns.push(turn);
      const last = turn.messages[turn.messages.length - 1];
      if (last.role === 'user') {
        const name = /«\s*(.+?)\s*»/.exec(last.text ?? '')?.[1] ?? last.text ?? '';
        return json(200, { text: '', engine: 'faux', tool_calls: [{ id: 't1', name: 'chercher_dossiers', input: { texte: name } }] });
      }
      const found = JSON.parse(last.content ?? '{}') as { dossiers?: { client: string; statut: string; lien: string }[] };
      const d = found.dossiers?.[0];
      const text = d
        ? `Le dossier de [${d.client}](${d.lien}) est au statut **${d.statut}**.`
        : 'Je ne trouve aucun dossier à ce nom.';
      json(200, { text, engine: 'faux', tool_calls: [] });
    });
  });
  await new Promise<void>((ok) => server.listen(port, ok));
  return { turns, close: () => new Promise<void>((ok) => server.close(() => ok())) };
}
