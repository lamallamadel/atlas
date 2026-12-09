import * as http from 'http';

/**
 * Faux Google Agenda pour le parcours 16 (port 8099, voir application-e2e-h2-mock.yml) : page
 * d'accord qui renvoie aussitôt vers Atlas avec un code, jetons, compte, événements, plages
 * occupées. Garde la trace des événements reçus.
 */
export interface FauxGoogle { events: { summary: string; location?: string }[]; close: () => Promise<void> }

export async function fauxGoogleAgenda(port = 8099): Promise<FauxGoogle> {
  const events: { summary: string; location?: string }[] = [];
  const server = http.createServer((req, res) => {
    const url = new URL(req.url ?? '/', `http://localhost:${port}`);
    let body = '';
    req.on('data', (c) => (body += c));
    req.on('end', () => {
      const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      if (url.pathname === '/auth') {
        // L'utilisateur accepte : retour vers l'adresse de rappel d'Atlas.
        const back = new URL(url.searchParams.get('redirect_uri')!);
        back.searchParams.set('code', 'code-parcours');
        back.searchParams.set('state', url.searchParams.get('state')!);
        res.writeHead(302, { Location: back.toString() });
        res.end();
      } else if (url.pathname === '/token') {
        json(200, { access_token: 'at-parcours', refresh_token: 'rt-parcours', expires_in: 3600 });
      } else if (url.pathname === '/userinfo') {
        json(200, { email: 'agent.parcours@gmail.test' });
      } else if (url.pathname.endsWith('/events') && req.method === 'POST') {
        const e = JSON.parse(body);
        events.push({ summary: e.summary, location: e.location });
        json(200, { id: `evt-${events.length}` });
      } else if (url.pathname.endsWith('/freeBusy')) {
        const d = new Date(Date.now() + 86400000).toISOString().slice(0, 10);
        json(200, { calendars: { primary: { busy: [{ start: `${d}T08:00:00Z`, end: `${d}T09:00:00Z` }] } } });
      } else {
        json(200, {});
      }
    });
  });
  await new Promise<void>((ok) => server.listen(port, ok));
  return { events, close: () => new Promise<void>((ok) => server.close(() => ok())) };
}
