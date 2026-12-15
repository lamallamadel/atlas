# Checklist de mise en production

> **Type** : Guide  
> **Statut** : Validé pour la liste ; responsable de l'acceptation à désigner  
> **Source de vérité** : Oui, pour ce qui doit être vrai avant de déployer une version et avant le lancement  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `1ceacaea`  
> **Dépendances** :  
- `docs/ops/deploiement.md` (procédure pas à pas), `docs/ops/runbook.md`, `docs/ops/sauvegardes-postgres.md`, `docs/ops/supervision.md`  
- `01_plan_qualite_tests.md`, `02_criteres_acceptation.md`, `05_securite_conformite.md`  
- `docs/adr/0007-flyway-en-production.md` (migrations lancées à la main)

Deux listes : la première avant **chaque** déploiement, la seconde **une seule fois** avant d'ouvrir la plateforme aux agences clientes (lancement prévu en mars 2027).

Acceptation d'une version : [à compléter] (qui dit « on déploie »). En attendant, c'est Adel.

## 1. Avant chaque déploiement

### Code et tests
- [ ] La version est fusionnée dans `master` ; les PR fusionnées sont listées dans `CHANGELOG.md`.
- [ ] Tests backend unitaires et E2E H2 verts ; les seuls échecs sont ceux listés dans `01_plan_qualite_tests.md` § 5.
- [ ] E2E PostgreSQL vert si la version touche une requête, une migration ou du SQL natif.
- [ ] Parcours Playwright touchés par la version rejoués.

### Migrations
- [ ] Les nouvelles migrations Flyway de la version sont listées (numéro et objet) dans la PR et le CHANGELOG.
- [ ] Sur le serveur, `infra/scripts/migrate-postgres.sh info` montre exactement ces migrations en attente.
- [ ] `infra/scripts/migrate-postgres.sh migrate` lancé : il prend une sauvegarde avant d'appliquer.
- [ ] Le job de déploiement relancé après la migration.

### Configuration
- [ ] Les nouveaux réglages de la version sont dans `infra/.env` sur le serveur (jamais dans le dépôt).
- [ ] Les modules coupés par défaut le restent si la décision n'a pas changé (Coop, mobile). L'API publique n'est activée par défaut que si elle est prête (CH-015).

### Après le déploiement
- [ ] `/actuator/health` : base et Redis en état `UP`.
- [ ] Connexion, recherche du portail, création d'un dossier et envoi d'un contact vérifiés à la main.
- [ ] Aucune nouvelle erreur dans les journaux pendant 15 minutes.
- [ ] En cas de problème : suivre « Revenir en arrière » dans `docs/ops/deploiement.md`.

## 2. Une seule fois, avant le lancement

### Exploitation
- [ ] Secret de déploiement en place dans GitHub (le déploiement automatique échoue sans lui).
- [ ] Sauvegarde quotidienne hors serveur en place, et une restauration réussie au moins une fois.
- [ ] Alertes reliées à une personne qui les reçoit (aujourd'hui, elles ne préviennent personne).
- [ ] Dépôt passé en privé (décision du 2026-12-14).
- [ ] Nom de domaine définitif choisi et configuré.

### Juridique et conformité
- [ ] Modèle de mandat relu par un avocat ; signature en ligne activée seulement après (`ATLAS_MANDATE_TEMPLATE_VALIDATED`).
- [ ] Pages légales relues et publiées (mentions légales, confidentialité, conditions, cookies).
- [ ] Déclaration ou autorisation CNDP faite pour les traitements de données personnelles (voir `05_securite_conformite.md`).

### Messages
- [ ] Compte WhatsApp Business d'Atlas et compte Twilio ouverts, si des agences choisissent le compte Atlas.
- [ ] Procédure d'installation WhatsApp pour une agence écrite (EX-MSG-013).

### Qualité
- [ ] Tests frontend exécutés en CI (passage à Node 22).
- [ ] Parcours Playwright verts trois fois de suite.
- [ ] Critères d'acceptation sans test (`02_criteres_acceptation.md` § 7) couverts ou acceptés comme risque.
