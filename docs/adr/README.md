# Décisions d'architecture (ADR)

- Type : registre des décisions d'architecture
- Gabarit : `docs/atlas-immobilier/_gabarits/adr.md`
- Les décisions de pilotage (produit, organisation, budget) sont dans le journal des décisions du pilotage, hors du dépôt.

Un ADR n'est jamais réécrit après son acceptation : une nouvelle décision le remplace et le cite. Les
ADR 0008 à 0013 sont rétroactifs : ils écrivent, le 2026-12-14, des choix déjà faits dans le code.

| N° | Décision | Statut |
|---|---|---|
| [0001](0001-outbox-pattern-for-messaging.md) | Outbox Pattern for Inter-Service Communication and Webhooks | Accepté |
| [0002](0002-indexeddb-for-offline-storage.md) | Service Worker and IndexedDB for Offline-First CRM | Accepté |
| [0003](0003-multi-tenant-isolation-strategy.md) | Multi-tenant Isolation Strategy | Accepté |
| [0004](0004-modele-unique-statut-dossier.md) | Modèle unique de statut de dossier (`case_type` + `status_code`) | Accepté |
| [0005](0005-proprietaire-organisation-personnelle-et-mandat.md) | Le propriétaire a sa propre organisation ; le mandat relie propriétaire et agence | Accepté et mis en œuvre |
| [0006](0006-donnees-apprentissage-issue-des-dossiers.md) | Données d'apprentissage — issue des dossiers clos, variables à horizon fixe | Accepté |
| [0007](0007-flyway-en-production.md) | Migrations Flyway en production | Accepté (option C, à la main) |
| [0008](0008-keycloak-et-mode-simule.md) | Authentification par Keycloak, avec un mode simulé | Accepté (rétroactif) |
| [0009](0009-brain-et-ml-service-en-python.md) | Intelligence dans des services Python à part : brain et ml-service | Accepté (rétroactif) ; partie ml-service remplacée par 0014 |
| [0010](0010-serveur-unique-docker-compose.md) | Un seul serveur avec docker compose | Accepté (rétroactif) |
| [0011](0011-pipeline-github-actions-seul.md) | Un seul pipeline : GitHub Actions | Accepté (rétroactif) |
| [0012](0012-signature-electronique-simple-loi-43-20.md) | Signature électronique simple des mandats (loi 43-20) | Accepté (rétroactif) |
| [0013](0013-whatsapp-cloud-api-et-twilio.md) | Messagerie : WhatsApp Cloud API de Meta, SMS et appels par Twilio | Accepté (rétroactif) |
| [0014](0014-modele-de-conversion-dans-brain.md) | Le modèle de conversion rejoint brain, ml-service est retiré | Accepté |
| [0015](0015-modele-client-compte-opportunite.md) | Client, compte et opportunité : le dossier devient une enveloppe | Accepté |
| [0016](0016-visio-livekit-hebergee.md) | La visio des réunions d'équipe passe par un serveur LiveKit à nous | Accepté pour le principe, à construire |
