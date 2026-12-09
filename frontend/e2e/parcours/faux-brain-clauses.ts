import * as http from 'http';

/**
 * Faux module « clauses » du brain pour le parcours 18 (port 8096, voir
 * application-e2e-h2-mock.yml) : un LLM est réglé, et la rédaction reprend chaque point convenu en
 * clause. Le dernier point est rédigé avec une durée différente (3 mois au lieu de 2) : Atlas doit
 * le signaler. Le vrai module est testé dans brain/tests/test_clauses.py.
 */
export interface FauxBrain { points: string[]; close: () => Promise<void> }

export async function fauxBrainClauses(port = 8096): Promise<FauxBrain> {
  const points: string[] = [];
  const server = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => (body += c));
    req.on('end', () => {
      const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      if (req.headers['x-api-key'] !== 'change-me-in-production') return json(401, { detail: 'clé' });
      if (req.url === '/api/document/capabilities') return json(200, { clauses: true });
      if (req.url === '/api/document/draft-clauses') {
        const p = JSON.parse(body).points as string;
        points.push(p);
        return json(200, {
          engine: 'ollama',
          clauses: [
            'Le vendeur laisse dans le bien la cuisine équipée, comprise dans le prix.',
            'Le vendeur libère les lieux dans un délai de 3 mois à compter de la signature de l’acte.',
          ],
        });
      }
      json(404, {});
    });
  });
  await new Promise<void>((ok) => server.listen(port, 'localhost', ok));
  return { points, close: () => new Promise<void>((ok) => server.close(() => ok())) };
}
