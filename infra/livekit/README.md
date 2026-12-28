# Serveur de visio d'Atlas Meeting

LiveKit et son relais TURN, sur une machine à part du CRM (ADR 0016). Une panne ici ne coupe que la salle : réunions, absences et comptes rendus continuent.

**Essayé le 2026-12-28 :** LiveKit 1.14.1, `livekit-client` 2.26.3, Chromium, sur une seule machine : entrée, son, image, main levée, relais TURN, micro coupé, deuxième onglet, participant retiré, fin pour tous, présences reçues par Atlas. **Pas encore essayé :** la charge (30 personnes), un réseau d'entreprise qui bloque l'UDP, Safari et Firefox.

## Avant de commencer

| À prévoir | Détail |
|---|---|
| Machine | Linux avec Docker, adresse IPv4 publique, chez le même hébergeur en France. Taille à fixer par l'essai de charge. |
| DNS | `visio.afroware.app` et `turn.afroware.app` vers cette adresse, en **DNS seul** (nuage gris) : le proxy de Cloudflare ne transporte pas ces flux. |
| Pare-feu, à ouvrir | 443 TCP, 7881 TCP, 3478 UDP, 50000-60000 UDP, et SSH pour vous seul |
| Pare-feu, à laisser fermé | Tout le reste, dont 7880 et 5349 |

## Installer

1. Certificat pour les deux noms, par le DNS de Cloudflare (aucun port de plus à ouvrir). Le jeton d'API Cloudflare, limité à la zone, va dans `/root/cloudflare.ini` (`dns_cloudflare_api_token = …`, droits 600).
   ```bash
   docker run --rm -v /etc/letsencrypt:/etc/letsencrypt -v /root/cloudflare.ini:/cf.ini:ro \
     certbot/dns-cloudflare certonly --dns-cloudflare --dns-cloudflare-credentials /cf.ini \
     --cert-name visio.afroware.app -d visio.afroware.app -d turn.afroware.app \
     --agree-tos -m <adresse de contact> --non-interactive
   ```
   Le certificat « Origin » de Cloudflare ne convient pas : les navigateurs ne le reconnaissent pas en direct.
2. Copier ce dossier sur la machine, puis `cp .env.example .env` et remplir `NODE_IP` et `LIVEKIT_API_SECRET` (`openssl rand -hex 32`).
3. `docker compose up -d`, puis `curl https://visio.afroware.app` doit répondre `OK`.
4. Sur le serveur d'Atlas, dans `infra/.env`, puis redémarrer le backend :
   ```
   LIVEKIT_URL=wss://visio.afroware.app
   LIVEKIT_API_KEY=atlas
   LIVEKIT_API_SECRET=<le même secret>
   ```
   `/plateforme/reglages` montre alors « Serveur de visio » rempli (rempli ne veut pas dire essayé).

Les deux machines doivent être à l'heure (NTP) : les accès durent 5 minutes.

## Entretenir

- **Certificat (90 jours) :** chaque semaine, par cron, la même image avec `renew`, puis `docker compose exec proxy nginx -s reload`. Le rechargement ne coupe pas les réunions en cours.
- **Mise à jour :** changer la version dans `docker-compose.yml`, jamais `latest`, relire les notes de version, refaire l'essai ci-dessus sur une autre machine, puis `docker compose up -d` hors des heures de travail : les réunions en cours sont coupées.
- **Changer le secret :** le changer des deux côtés ; les réunions en cours sont coupées.
- **Arrêter :** vider les trois `LIVEKIT_…` côté Atlas et redémarrer le backend (la salle n'est plus proposée, une réunion en cours finit à son heure), puis `docker compose down` ici.
- **Journaux :** `docker compose logs livekit`. Ils ne contiennent ni nom ni e-mail, seulement des numéros de participants et des adresses IP.

## Avant d'ouvrir le module à une agence

- Essai de charge : 30 personnes, caméras allumées, pendant 30 minutes.
- Essai depuis un réseau qui bloque l'UDP (TURN par TLS sur 443), depuis un téléphone, et avec Safari et Firefox.
- Déclaration CNDP complétée.
