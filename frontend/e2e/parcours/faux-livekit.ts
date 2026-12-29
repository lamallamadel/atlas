import * as crypto from 'crypto';
import * as http from 'http';
import { Socket } from 'net';

/**
 * Faux serveur LiveKit pour le parcours 42 (port 8094, voir application-e2e-h2-mock.yml) : l'API
 * `RoomService` qu'Atlas appelle, et les messages signés qu'il envoie à Atlas. Il ne transporte ni
 * son ni image : le navigateur reste sur « Connexion à la salle… ».
 */
export interface FauxLiveKit {
  /** Salles créées par Atlas, dans l'ordre. */
  creees: string[];
  /** Quelqu'un entre dans la dernière salle : LiveKit le compte présent et prévient Atlas. */
  entre: (participantId: number) => Promise<number>;
  /** Le même message, signé avec une autre clé. */
  imposteur: (participantId: number) => Promise<number>;
  ouverte: (salle: string) => boolean;
  close: () => Promise<void>;
}

const CLE = 'cle-parcours';
const SECRET = 'secret-de-parcours-assez-long-pour-hs256';
const b64url = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64url');

function signature(corps: string, secret: string): string {
  const s = Math.floor(Date.now() / 1000);
  const sha256 = crypto.createHash('sha256').update(corps).digest('base64');
  const contenu = `${b64url({ alg: 'HS256', typ: 'JWT' })}.${b64url({ iss: CLE, nbf: s - 10, exp: s + 300, sha256 })}`;
  return `${contenu}.${crypto.createHmac('sha256', secret).update(contenu).digest('base64url')}`;
}

export async function fauxLiveKit(atlas: string, port = 8094): Promise<FauxLiveKit> {
  const salles = new Map<string, Set<string>>();
  const creees: string[] = [];
  const ouverts = new Set<Socket>();
  // Sans écouteur « upgrade », Node lit comme une requête ordinaire l'appel d'Atlas, dont le client
  // Java propose HTTP/2, et la liaison du navigateur, laissée sans réponse.
  const server = http.createServer((req, res) => {
    if (req.url?.startsWith('/rtc')) return;
    let corps = '';
    req.on('data', (c) => (corps += c));
    req.on('end', () => {
      const json = (code: number, o: unknown) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
      const methode = (req.url ?? '').match(/^\/twirp\/livekit\.RoomService\/(\w+)$/)?.[1];
      const demande = methode ? JSON.parse(corps || '{}') : {};
      const salle = salles.get(demande.room);
      const absent = () => json(404, { code: 'not_found', msg: 'does not exist' });
      if (methode === 'CreateRoom') {
        if (!salles.has(demande.name)) { salles.set(demande.name, new Set()); creees.push(demande.name); }
        json(200, {});
      } else if (methode === 'ListRooms') json(200, { rooms: [...salles.keys()].map((name) => ({ name })) });
      else if (methode === 'ListParticipants') json(200, { participants: [...(salle ?? [])].map((identity) => ({ identity })) });
      else if (methode === 'DeleteRoom') { if (salles.delete(demande.room)) json(200, {}); else absent(); }
      else if (methode === 'GetParticipant') { if (salle?.has(demande.identity)) json(200, { identity: demande.identity }); else absent(); }
      else if (methode === 'RemoveParticipant') { if (salle?.delete(demande.identity)) json(200, {}); else absent(); }
      else absent();
    });
  });
  server.on('connection', (s) => { ouverts.add(s); s.on('close', () => ouverts.delete(s)); });
  await new Promise<void>((ok) => server.listen(port, ok));

  const previent = async (participantId: number, secret: string) => {
    const salle = creees.at(-1)!;
    const corps = JSON.stringify({ event: 'participant_joined', createdAt: `${Math.floor(Date.now() / 1000)}`, room: { name: salle }, participant: { identity: `p${participantId}` } });
    const r = await fetch(`${atlas}/api/v1/webhooks/livekit`, { method: 'POST', headers: { 'Content-Type': 'application/webhook+json', Authorization: signature(corps, secret) }, body: corps });
    return r.status;
  };
  return {
    creees,
    entre: (id) => { salles.get(creees.at(-1)!)!.add(`p${id}`); return previent(id, SECRET); },
    imposteur: (id) => previent(id, 'un-autre-secret-assez-long-pour-hs256'),
    ouverte: (salle) => salles.has(salle),
    close: () => new Promise<void>((ok) => { server.close(() => ok()); ouverts.forEach((s) => s.destroy()); }),
  };
}
