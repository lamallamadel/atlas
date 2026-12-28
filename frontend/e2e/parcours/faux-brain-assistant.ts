import * as http from 'http';

/**
 * Faux modèle de l'assistant Atlas IA pour les parcours 26 et 27 (port 8095, voir
 * application-e2e-h2-mock.yml). À une question, il demande l'outil `chercher_dossiers` avec le nom
 * cité entre guillemets (ou prend le dossier cité avec @, donné dans le contexte). Si la question
 * parle de visite ou de tâche, il propose ensuite la carte (`proposer_rendez_vous` demain à 10 h,
 * `proposer_tache`) ; sinon il répond avec un lien vers le dossier. Il garde chaque tour reçu. Le
 * vrai tour est testé dans brain/tests/test_assistant.py. Une question avec pièces jointes (parcours 31)
 * reçoit une réponse qui les nomme, sans outil.
 */
interface Turn {
  messages: { role: string; text?: string; content?: string; attachments?: { name: string; media_type: string; data: string }[] }[];
  tools: { name: string }[];
  context: string;
}
export interface FauxAssistant { turns: Turn[]; close: () => Promise<void> }

export async function fauxBrainAssistant({ port = 8095, debut = '' } = {}): Promise<FauxAssistant> {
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
      const msgs = turn.messages;
      const last = msgs[msgs.length - 1];
      const question = [...msgs].reverse().find((m) => m.role === 'user')?.text ?? '';
      const intent = /visite/i.test(question) ? 'visite' : /tâche/i.test(question) ? 'tache' : null;
      const propose = (dossierId: number) => {
        // Demain, ou lundi : l'agenda refuse le dimanche.
        const d = new Date(Date.now() + 86_400_000);
        if (d.getUTCDay() === 0) d.setUTCDate(d.getUTCDate() + 1);
        const demain = d.toISOString().slice(0, 10);
        const call = intent === 'visite'
          ? { id: 'p1', name: 'proposer_rendez_vous', input: { dossier_id: dossierId, debut: debut || `${demain} 10:00`, lieu: 'Agence' } }
          : { id: 'p1', name: 'proposer_tache', input: { dossier_id: dossierId, titre: 'Rappeler le client', echeance: `${demain} 09:00` } };
        return json(200, { text: '', engine: 'faux', tool_calls: [call] });
      };
      if (last.role === 'user' && last.attachments?.length) {
        const noms = last.attachments.map((a) => `« ${a.name} » (${a.media_type})`).join(', ');
        return json(200, { text: `J’ai lu ${noms} : mandat exclusif de trois mois.`, engine: 'faux', tool_calls: [] });
      }
      if (last.role === 'user') {
        const cited = /Cité par l'utilisateur : le dossier (\d+)/.exec(String(turn.context ?? ''));
        if (cited && intent) return propose(Number(cited[1]));
        const name = /«\s*(.+?)\s*»/.exec(last.text ?? '')?.[1] ?? last.text ?? '';
        return json(200, { text: '', engine: 'faux', tool_calls: [{ id: 't1', name: 'chercher_dossiers', input: { texte: name } }] });
      }
      const result = JSON.parse(last.content ?? '{}') as {
        dossiers?: { id: number; client: string; statut: string; lien: string }[]; carte?: number; erreur?: string;
      };
      if (result.carte) return json(200, { text: 'Voici la carte : vérifiez-la, puis confirmez.', engine: 'faux', tool_calls: [] });
      if (result.erreur) return json(200, { text: `Impossible : ${result.erreur}`, engine: 'faux', tool_calls: [] });
      const d = result.dossiers?.[0];
      if (d && intent) return propose(d.id);
      const text = d
        ? `Le dossier de [${d.client}](${d.lien}) est au statut **${d.statut}**.`
        : 'Je ne trouve aucun dossier à ce nom.';
      json(200, { text, engine: 'faux', tool_calls: [] });
    });
  });
  await new Promise<void>((ok) => server.listen(port, ok));
  return { turns, close: () => new Promise<void>((ok) => server.close(() => ok())) };
}
