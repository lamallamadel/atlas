# SF-09 Messagerie WhatsApp et SMS : parler au client là où il répond

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code)  
> **Source de vérité** : Oui (canaux, fenêtre de 24 h, modèles, boîte d'envoi)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `ab3cf33`  
> **Dépendances** :  
- `docs/adr/0013-whatsapp-cloud-api-et-twilio.md` (choix des fournisseurs)  
- `docs/adr/0001-outbox-pattern-for-messaging.md` (boîte d'envoi)  
- `docs/atlas-immobilier/02_fonctionnel/02_regles_metier.md` §2 (consentement)  
- `docs/whatsapp-test-setup.md` (installation d'un numéro de test)

## 1. En bref

Chaque agence branche son propre numéro WhatsApp Business (API officielle de Meta) et ses modèles approuvés. Les messages du client arrivent par webhook dans le dossier ; l'agent répond depuis le dossier. Hors de la fenêtre de 24 h ouverte par le dernier message du client, seul un modèle approuvé peut partir. Les SMS et appels passent par Twilio. Tout envoi passe par la boîte d'envoi, avec reprise et suivi des coûts.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Client final | aucun (numéro de téléphone) | Écrit et reçoit sur WhatsApp ou par SMS |
| Agent | `PRO` | Répond depuis le dossier, envoie un modèle |
| Administrateur d'agence | `ADMIN` | Branche le numéro, gère les modèles, active ou coupe le canal |
| Équipe Atlas | `SUPER_ADMIN` | Diagnostic : files de reprise, quotas, erreurs |
| Meta, Twilio | fournisseurs | Acheminent les messages, approuvent les modèles (Meta) |

## 3. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-MSG-001 | L'administrateur enregistre le numéro WhatsApp de l'agence et ses secrets ; les secrets s'écrivent, ils ne se relisent pas. | Livré |
| EX-MSG-002 | L'administrateur teste la configuration et active ou coupe le canal. | Livré |
| EX-MSG-003 | Les messages entrants arrivent par webhook et sont rattachés au dossier du numéro. | Livré |
| EX-MSG-004 | L'agent répond en texte libre dans la fenêtre de 24 h ouverte par le dernier message du client. | Livré |
| EX-MSG-005 | Hors fenêtre, seul un modèle approuvé par Meta peut partir ; sinon refus 409. | Livré |
| EX-MSG-006 | Les modèles ont des versions, un aperçu, des variables, et un statut suivi auprès de Meta (approuvé, en pause, désactivé). | Livré |
| EX-MSG-007 | Tout envoi passe par la boîte d'envoi, avec reprise automatique et journal. | Livré |
| EX-MSG-008 | Un envoi refusé pour consentement renvoie 422 avec la raison (règles métier §2). | Livré |
| EX-MSG-009 | Les codes à usage unique et les alertes partent sur WhatsApp, puis par SMS en secours. | Livré |
| EX-MSG-010 | Un accusé de réception automatique part à un nouveau prospect si l'agence a activé `module.lead_auto_ack`. | Livré |
| EX-MSG-011 | L'équipe Atlas voit les files de reprise, les quotas et les erreurs fréquentes, et peut simuler un envoi. | Livré |
| EX-MSG-012 | L'agence choisit à l'installation : brancher ses propres comptes Meta et Twilio (elle paie, hors quota), ou envoyer par le compte Atlas, avec les messages inclus jusqu'au quota de son palier (décisions du 2026-12-14 ; quotas validés dans SF-08). | Livré, sauf l'installation des comptes d'Atlas : l'équipe Atlas renseigne les identifiants Meta et Twilio d'Atlas sur l'agence et passe son mode à « compte Atlas » (`billing_mode`, migration V193) |
| EX-MSG-014 | Pour une agence sur le compte Atlas, un compteur mensuel par catégorie (utilitaire, marketing, SMS) décompte le quota, prévient l'agence à 80 % et à 100 %, puis bloque les envois à modèle ou décompte un pack acheté. | Livré, en un seul compteur d'unités par mois (un message à modèle = 1, un SMS = 10), sans séparer utilitaire et marketing. Pack ajouté par l'équipe Atlas ; paiement du pack non branché |
| EX-MSG-013 | L'installation du numéro et des modèles est accompagnée pour chaque nouvelle agence. | À faire (procédure à écrire) |

## 4. Règles

| ID | Règle |
|---|---|
| R-MSG-01 | La fenêtre de 24 h est calculée à partir du dernier message reçu du client (`whatsapp_session_window`). |
| R-MSG-02 | Un message du client n'est pas un accord pour de la prospection : la prospection exige `MARKETING` accordé avec preuve d'opt-in double. |
| R-MSG-03 | Chaque agence envoie depuis son propre numéro ; les codes du propriétaire partent du numéro de l'organisation de la plateforme. |
| R-MSG-04 | Un envoi n'est jamais fait directement par le service métier : il est écrit dans la boîte d'envoi, puis traité. |
| R-MSG-05 | En développement seulement (`atlas.owner.otp.log-codes=true`), un code peut être écrit dans les journaux si aucun fournisseur ne répond. |

## 5. API

| Méthode et chemin | Rôle | Usage |
|---|---|---|
| `GET, POST /api/v1/webhooks/whatsapp/inbound` | Meta (signature) | Vérification et réception des messages |
| `POST /api/v1/dossiers/{id}/whatsapp/reply` | ADMIN, PRO | Réponse dans la fenêtre de 24 h |
| `/api/whatsapp/templates/**` | ADMIN | Modèles : versions, aperçu, activation, statut Meta |
| `/api/v1/integrations/whatsapp/config` (+ `/test`, `/enabled`) | ADMIN, SUPER_ADMIN | Configuration du numéro |
| `/api/v1/admin/whatsapp/**` | SUPER_ADMIN | Diagnostic : sessions, file de reprise, quotas, erreurs, envoi simulé |

## 6. Critères et tests

- Tests backend : `WhatsAppWebhookIntegrationTest`, `WhatsAppOutboundFlowBackendE2ETest`, `WhatsAppRetryAndRateLimitIntegrationTest`, `DossierWhatsAppReplyBackendE2ETest`, `WhatsAppErrorCodeIntegrationTest`.
- Alertes de la messagerie sortante : `infra/prometheus/alerts.yml` (elles ne préviennent encore personne, voir le runbook).

## 7. Questions ouvertes

- Autoriser un pitch dans la fenêtre de 24 h d'un message client ? Accepter un « OUI » dans la conversation comme opt-in ? (règles métier §2)
- Décidé le 2026-12-14 : messages inclus jusqu'à un quota sur le compte Atlas, et l'agence garde le choix de brancher ses propres comptes (hors quota). Quotas validés le 2026-12-14 (SF-08). Reste à choisir le montage du compte Atlas : fournisseur technique Meta (chaque agence garde son numéro, Meta facture Atlas) ou numéro partagé Atlas (les 1 000 réponses gratuites par mois seraient alors partagées entre toutes les agences).
