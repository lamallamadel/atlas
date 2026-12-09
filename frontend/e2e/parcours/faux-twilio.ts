import * as crypto from 'crypto';
import * as http from 'http';

/**
 * Faux Twilio pour le parcours 17 (port 8098, voir application-e2e-h2-mock.yml). Le compte et le
 * numéro donnés sont reconnus ; un appel lancé est « décroché » par l'agent puis par le client :
 * Twilio rappelle Atlas (instructions, puis fin de l'appel au client), avec des signatures valables.
 */
export const SID = 'AC' + 'a'.repeat(32);
export const TOKEN = 'jeton-twilio-parcours';
export const NUMERO = '+212522001122';

export interface FauxTwilio { dialed: string[]; close: () => Promise<void> }

function sign(url: string, params: Record<string, string>): string {
  const data = url + Object.keys(params).sort().map((k) => k + params[k]).join('');
  return crypto.createHmac('sha1', TOKEN).update(data).digest('base64');
}

async function rappel(url: string, params: Record<string, string>): Promise<string> {
  const r = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'X-Twilio-Signature': sign(url, params) },
    body: new URLSearchParams(params).toString(),
  });
  return r.text();
}

export async function fauxTwilio(port = 8098): Promise<FauxTwilio> {
  const dialed: string[] = [];
  const basic = 'Basic ' + Buffer.from(`${SID}:${TOKEN}`).toString('base64');
  const server = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => (body += c));
    req.on('end', () => {
      const url = new URL(req.url ?? '/', `http://localhost:${port}`);
      const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      if (req.headers.authorization !== basic) return json(401, { code: 20003 });
      if (url.pathname.endsWith('/IncomingPhoneNumbers.json')) {
        return json(200, { incoming_phone_numbers: url.searchParams.get('PhoneNumber') === NUMERO
          ? [{ phone_number: NUMERO, friendly_name: 'Agence parcours', capabilities: { voice: true } }] : [] });
      }
      if (url.pathname.endsWith('/Calls.json')) {
        const p = new URLSearchParams(body);
        dialed.push(p.get('To')!);
        json(201, { sid: 'CA' + dialed.length, status: 'queued' });
        // L'agent décroche, puis le client ; conversation de 2 min 05.
        setTimeout(async () => {
          const twiml = await rappel(p.get('Url')!, { CallSid: 'CA' + dialed.length, CallStatus: 'in-progress' });
          const action = /action="([^"]+)"/.exec(twiml)?.[1];
          const client = /<Number>([^<]+)<\/Number>/.exec(twiml)?.[1];
          if (client) dialed.push(client);
          if (action) {
            setTimeout(() => rappel(action, { CallSid: 'CA' + dialed.length, DialCallStatus: 'completed', DialCallDuration: '125' }), 1500);
          }
        }, 1500);
        return;
      }
      json(404, {});
    });
  });
  await new Promise<void>((ok) => server.listen(port, ok));
  return { dialed, close: () => new Promise<void>((ok) => server.close(() => ok())) };
}
