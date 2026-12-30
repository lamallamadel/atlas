import * as http from 'http';

/**
 * Faux Meta du parcours 45 (port 8093, voir application-e2e-h2-mock.yml) : reçoit les modèles
 * WhatsApp de l'agence et les garde « en attente » jusqu'à la décision du parcours.
 */
export interface ModeleRecu { id: string; name: string; language: string; category: string; status: string; components: any[] }
export interface FauxMeta { modeles: ModeleRecu[]; close: () => Promise<void> }

export async function fauxMeta(port = 8093): Promise<FauxMeta> {
  const modeles: ModeleRecu[] = [];
  const server = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => (body += c));
    req.on('end', () => {
      const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      if (!(req.headers.authorization ?? '').startsWith('Bearer ')) return json(401, { error: { code: 190 } });
      if (!(req.url ?? '').split('?')[0].endsWith('/message_templates')) return json(200, { success: true });
      if (req.method === 'GET') return json(200, { data: modeles, paging: {} });
      const m = JSON.parse(body);
      const recu = { ...m, id: `45${Date.now()}`, status: 'PENDING' } as ModeleRecu;
      modeles.push(recu);
      json(200, { id: recu.id, status: 'PENDING', category: recu.category });
    });
  });
  await new Promise<void>((ok, ko) => { server.once('error', ko); server.listen(port, ok); });
  return { modeles, close: () => new Promise((ok) => { server.closeAllConnections(); server.close(() => ok()); }) };
}
