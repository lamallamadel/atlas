# Contexte, conteneurs et stratégie de solution

- Type : architecture (arc42 §3, §4 et §5, niveaux 1 et 2 du modèle C4)
- Statut : en vigueur
- Source de vérité : `infra/docker-compose.yml`, `backend/pom.xml`, `frontend/package.json`, `brain/`, `ml-service/`
- Dernière vérification : 2026-12-14 (master, migration V191)

## 1. Contexte (C4 niveau 1)

Atlas Immobilier est un CRM et un portail immobilier pour les agences marocaines, avec une bourse aux
mandats au lancement (mars 2027). Un seul environnement sert de démonstration et de production.

```mermaid
flowchart LR
  agent([Agent, manager, administrateur d'agence])
  proprio([Propriétaire particulier])
  acheteur([Acheteur ou locataire])
  superadmin([Équipe Atlas : super-admin])
  atlas[[Atlas Immobilier]]
  meta[WhatsApp Cloud API de Meta]
  twilio[Twilio : SMS et appels]
  portails[Mubawab, Avito]
  agenda[Google Agenda, Outlook]
  stripe[Stripe : abonnements]
  llm[OpenAI, facultatif]
  cf[Cloudflare : DNS et proxy]

  agent -->|espace Pro| atlas
  proprio -->|espace propriétaire| atlas
  acheteur -->|portail, vitrine| atlas
  superadmin -->|administration| atlas
  atlas <-->|messages et webhooks| meta
  atlas <-->|SMS, codes, appels| twilio
  portails -->|lisent les flux XML| atlas
  atlas <-->|synchronisation| agenda
  atlas <-->|paiement, webhooks| stripe
  atlas -->|textes, lecture d'images| llm
  cf --> atlas
```

| Acteur ou système | Ce qu'il échange avec Atlas |
|---|---|
| Agences (agent, manager, administrateur) | Dossiers, annonces, rendez-vous, messages, mandats, équipe, réglages |
| Propriétaires | Annonce de leur bien, messagerie avec les prospects, mandats et signature (ADR 0005, ADR 0012) |
| Acheteurs et locataires | Recherche sur le portail, demandes de contact, alertes, réservation de visites |
| Super-admin (équipe Atlas) | Agences, modules, modération, facturation |
| WhatsApp Cloud API (Meta) | Messages sortants et réponses entrantes par webhook (ADR 0013) |
| Twilio | SMS (codes à usage unique, alertes), appels (ADR 0013) |
| Mubawab, Avito | Lisent les flux XML des annonces publiées, avec une clé d'API |
| Stripe | Abonnements et paiements des agences |
| OpenAI (facultatif) | Rédaction et lecture d'images par le brain, désactivé par défaut |

## 2. Stratégie de solution (arc42 §4)

| Choix | Pourquoi | Référence |
|---|---|---|
| Un backend Spring Boot monolithique, découpé par domaine (paquets `mandate`, `neuf`, `owner`, `billing`…) | Une petite équipe, un seul déploiement ; les frontières de domaine restent dans le code | — |
| Multi-agence dans une seule base, cloisonnement par `org_id` | Coût et exploitation d'une seule base ; isolation garantie par un filtre Hibernate et des contrôles d'en-tête | ADR 0003 |
| Authentification par Keycloak, avec un mode simulé pour le développement et la démonstration | Standard OAuth2 sans écrire l'authentification ; démonstration possible sans Keycloak | ADR 0008 |
| Intelligence à part, en Python : brain (FastAPI) et ml-service (Flask) | Écosystème Python pour les modèles ; le backend reste disponible si le brain ne répond pas | ADR 0009 |
| Événements sortants par la boîte d'envoi (outbox) | Un prestataire lent ou en panne ne bloque pas une transaction | ADR 0001 |
| Un seul serveur, `docker compose` | Simplicité et coût avant les 50 premières agences | ADR 0010 |
| Un seul pipeline, GitHub Actions ; migrations à la main | Une seule façon de livrer ; une migration n'est jamais jouée par surprise | ADR 0011, ADR 0007 |
| Modules activables par agence | Masquer ce qui n'est pas prêt (Coop, API publique) sans branche de code | spec 05 |

## 3. Conteneurs (C4 niveau 2)

```mermaid
flowchart TB
  subgraph serveur[Serveur unique : docker compose]
    nginx[Nginx 1.27 : ports 80 et 443]
    front[Frontend Angular 21 : fichiers statiques servis par Nginx]
    backend[Backend Spring Boot 4.0.10, Java 25]
    brain[Brain FastAPI : scoring, doublons, fraude, rapprochement, proposition, négociation, agent, documents, vision]
    ml[ml-service Flask : modèle de conversion, profil ml]
    pg[(PostgreSQL 16)]
    redis[(Redis 7 : cache, limites de débit)]
    kc[Keycloak 24]
    es[(Elasticsearch 8.17)]
    elk[Logstash, Filebeat, Kibana]
    prom[Prometheus, Grafana]
    ollama[Ollama : profil ai, facultatif]
  end
  nginx --> front
  nginx --> backend
  nginx --> kc
  backend --> pg
  backend --> redis
  backend --> kc
  backend --> brain
  backend --> ml
  backend --> es
  brain --> ollama
  elk --> es
  prom --> backend
  kc --> pg
```

| Conteneur | Technologie | Rôle | Démarré par défaut |
|---|---|---|---|
| `nginx` | nginx 1.27 | Entrée HTTP(S), sert le frontend, relaie `/api` et Keycloak ; seuls ports ouverts sur Internet (80, 443) | oui |
| `backend` | Spring Boot 4.0.10, Java 25 | Toute la logique métier et les API REST (voir [index de l'API](09b_index_api.md)) | oui |
| frontend | Angular 21 | Vitrine, portail, espace Pro, espace propriétaire ; fichiers statiques | oui (dans Nginx) |
| `postgres` | PostgreSQL 16 | Base unique ; schéma par migrations Flyway (V1 à V191) | oui |
| `redis` | Redis 7 | Cache et limites de débit | oui |
| `keycloak` | Keycloak 24 | Comptes et jetons OAuth2 (inutile en mode simulé) | oui |
| `brain` | Python, FastAPI | Neuf services d'aide à la décision, protégés par `BRAIN_API_KEY` | oui |
| `ml-service` | Python, Flask | Modèle de conversion (entraînement, prédiction) | non (profil `ml`) |
| `ollama` | Ollama | Modèle de langue local, à la place d'OpenAI | non (profil `ai`) |
| `elasticsearch`, `logstash`, `filebeat`, `kibana` | Elastic 8.17 | Recherche et journaux | oui |
| `prometheus`, `grafana` | Prometheus 2.54, Grafana 11.6 | Métriques et tableaux de bord ([supervision](../../ops/supervision.md)) | oui |
| `adminer` | Adminer | Consultation de la base, sur 127.0.0.1 seulement | oui |

Tous les ports sauf ceux de Nginx sont publiés sur `127.0.0.1` : ils ne sont pas joignables depuis
Internet (correctif de la PR #123).

## 4. Ce qui reste à décider ou à écrire

- Vue des composants du backend (C4 niveau 3), domaine par domaine : prochaine vague.
- Le conteneur `adminer` et la pile ELK complète sont-ils nécessaires en production ? (décision ouverte au journal du pilotage).
- Domaine définitif : pas encore choisi (pilotage).
