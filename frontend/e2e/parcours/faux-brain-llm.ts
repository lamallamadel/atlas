import * as http from 'http';

/**
 * Faux contrôle de fournisseur du brain (`POST /api/llm/check`) pour le parcours 31, sur le port de
 * l'assistant (8095, voir application-e2e-h2-mock.yml). Une clé « sk-ant-bon » est acceptée ; une
 * autre est refusée avec le code du vrai brain. Le vrai contrôle est testé dans brain/tests/test_llm_check.py.
 */
export interface FauxLlm { keysSeen: string[]; close: () => Promise<void> }

export async function fauxBrainLlm(port = 8095): Promise<FauxLlm> {
  const keysSeen: string[] = [];
  const server = http.createServer((req, res) => {
    const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
    req.resume();
    req.on('end', () => {
      if (req.headers['x-api-key'] !== 'change-me-in-production') return json(401, { detail: 'clé' });
      if (req.url !== '/api/llm/check') return json(404, {});
      const key = String(req.headers['x-llm-api-key'] ?? '');
      keysSeen.push(key);
      if (key !== 'sk-ant-bon') return json(422, { code: 'LLM_KEY_REFUSED', message: 'Clé refusée.' });
      return json(200, { ok: true, model: String(req.headers['x-llm-model'] ?? '') });
    });
  });
  await new Promise<void>((ok) => server.listen(port, ok));
  return { keysSeen, close: () => new Promise<void>((ok) => server.close(() => ok())) };
}
