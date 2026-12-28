# ADR 0016 : La visio des réunions d'équipe passe par un serveur LiveKit à nous

## Status
Accepté pour le principe (Adel, 2026-12-28). Côté Atlas, c'est construit et essayé avec un LiveKit local (SF-32, lot 3, `infra/livekit`) ; le serveur reste à commander. Complète l'ADR 0010.

## Contexte
Atlas Meeting (SF-32) montre une salle dans Atlas : vignettes, partage d'écran, main levée. SF-16 ne prévoyait qu'un lien Google Meet ou Microsoft Teams.

| Option | Pour | Contre |
|---|---|---|
| Lien Meet ou Teams | Rien à exploiter | Pas de salle dans Atlas, présences inconnues, un compte Google ou Microsoft par membre |
| Service de visio facturé à l'usage | Peu d'exploitation | Son et image confiés à un tiers de plus, coût variable |
| **LiveKit hébergé par nous** | Salle dans Atlas, flux sur nos serveurs, logiciel libre (Apache 2.0) | Un serveur et des ports UDP de plus à exploiter |

L'ADR 0010 pose un serveur par environnement, dont seul Nginx est exposé, derrière Cloudflare. La visio ne rentre pas dans ce cadre : le proxy web de Cloudflare ne transporte pas ses flux UDP, et un pic d'usage ralentirait le CRM.

## Décision
1. **Un serveur à part**, chez le même hébergeur en France, avec LiveKit, son relais TURN et un proxy TLS. Le CRM reste sur son serveur ; une panne de visio ne coupe que la salle.
2. **Réseau :** deux sous-domaines en DNS seul, hors proxy Cloudflare (signalisation et TURN), que le proxy TLS distingue par leur nom sur le même port. Ouverts : 443 TCP, 7881 TCP, 50000-60000 UDP, 3478 UDP (STUN et TURN). Le port 7880 reste local. `stun_servers` désigne notre serveur : par défaut, les navigateurs interrogeraient ceux de Google.
3. **Accès :** le backend signe un jeton HS256 (bibliothèque `jjwt`, déjà présente) de 5 minutes, pour une seule salle. L'identité est `p<numéro du participant>`, sans e-mail ni identifiant Keycloak. Les droits d'administration de la salle ne quittent jamais le backend.
4. **Pilotage :** le backend appelle l'API HTTP (Twirp) `RoomService` sans SDK, comme pour Stripe, Twilio et Odoo : `CreateRoom` (`empty_timeout` et `departure_timeout` à 600 s, 30 personnes), `DeleteRoom`, `RemoveParticipant`, `MutePublishedTrack`, `ListRooms`. Les tests visent un faux serveur local.
5. **Présences :** LiveKit appelle `POST /api/v1/webhooks/livekit`. Le jeton de l'en-tête `Authorization` et l'empreinte SHA-256 du corps sont vérifiés ; sans clé, rien n'est accepté. Une vérification toutes les 5 minutes rattrape un webhook perdu.
6. **Temps réel de la salle :** canal de données et attributs LiveKit pour la main, la présentation et la discussion ; les notes sont écrites par l'API REST d'Atlas, puis un signal demande aux autres de relire. Le canal `/ws` actuel n'est pas réutilisé : `WebSocketConfig` accepte toutes les origines et ne contrôle pas l'agence.
7. **Navigateur :** `livekit-client` (Apache 2.0) chargé seulement à l'entrée dans une réunion.
8. **Pas d'enregistrement :** ni service Egress, ni droit `roomRecord` dans les jetons ; `enable_remote_unmute` reste à faux.

## Conséquences
- Un serveur de plus à payer, à surveiller et à mettre à jour, avec ses certificats. Taille à fixer par un essai de charge avant l'ouverture : ce document ne la suppose pas.
- Le serveur voit passer son et image en clair : chiffrement entre navigateur et serveur, pas de bout en bout.
- La déclaration CNDP doit citer ce traitement et l'hébergement en France.
- Un participant exclu pourrait se reconnecter tant que son jeton de 5 minutes est valable. L'option `token_revocation` de LiveKit est allumée dans `infra/livekit/livekit.yaml`, et Atlas fait ressortir toute personne qui n'est plus invitée.
- `LIVEKIT_URL`, `LIVEKIT_API_KEY` et `LIVEKIT_API_SECRET` rejoignent `/plateforme/reglages`, sans leur valeur. Sans elles, réunions et absences marchent, la salle n'est pas proposée.
- Meet et Teams restent prévus pour les rendez-vous avec un client (SF-16).

## Références
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-32_atlas_meeting.md`, `docs/superpowers/plans/2026-12-28-atlas-meeting.md`
- ADR 0010 (serveur unique), SF-16 (Meet et Teams)
- LiveKit, lu le 2026-12-28 : `config-sample.yaml` (dépôt `livekit/livekit`), `livekit_room.proto`, `auth/grants.go` et `webhook/verifier.go` (dépôt `livekit/protocol`)
