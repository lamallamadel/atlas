# Inventaire : routes du backend face aux écrans

État au 2026-12-08. Ce document se regénère en partie avec `python scripts/tests/routes_sans_ecran.py`.
Le script est heuristique : il reconnaît les chemins par leurs segments littéraux. Chaque ligne
ci-dessous a donc été relue à la main.

**Méthode.** Pour chaque contrôleur, on cherche les fichiers du frontend qui appellent ses chemins. On
regarde ensuite si ces fichiers sont atteignables depuis `main.ts` (routes, imports, chargement
paresseux). On cherche aussi les appels d'écrans vers des chemins que le backend n'a pas.

**Résultat brut.**
- 114 contrôleurs.
- 74 ont un écran.
- 18 ne sont appelés que par du code jamais branché (service ou page hors routes).
- 22 ne sont appelés nulle part.
- 133 fichiers du frontend ne sont atteints par aucune route, dont 70 composants.

## 1. Fonctions vendues sans écran

Ce sont les cas les plus graves : la vitrine ou la grille tarifaire promettent la fonction, et aucun
écran ne permet de s'en servir.

| Fonction | Routes du backend | Frontend | Promesse |
|---|---|---|---|
| **Programmes neufs (promoteurs)** : programmes, lots, réservations | `/api/v1/programs` (3), `/programs/{id}/lots` (2), `/lots/{id}/reservations` (4 avec l'annulation) | **Fait** : *Immobilier → Programmes neufs* (module `module.neuf`), liste, fiche du programme, lots, réservation pour un dossier, vente confirmée, réservation annulée ; parcours 12. | Publication sur le portail (`/publish`, `/unpublish`), visite 3D (`PATCH` programme et lot), statistiques (`/stats`) dans la fiche ; pages publiques `/programmes` et `/programmes/:id` (`/api/v1/portal/programmes`) avec simulateur de crédit et réservation en ligne d'un lot ; parcours 14. `/biz/promoteurs` décrit ces fonctions ; **retiré par choix** : l'envoi automatique des disponibilités. |
| **Accès API (portail développeur)** | `/api/v1/developer/**` (11) | **Fait** : *Paramètres → Accès API* (admin), parcours 11. L'ancienne page non routée est remplacée. | Palier Réseau : « Accès API » (pas encore réservé à ce palier côté serveur) |
| **Rapports automatiques par e-mail** | `/api/v1/scheduled-reports` (6) | **Fait** : *Rapports → Envoi par e-mail* (manager, admin), hebdomadaire ou mensuel, CSV joint ; parcours 36. | `/biz/agences` : « Rapports hebdomadaires envoyés automatiquement » |
| **Application mobile dédiée** | — | — | `/biz/agences` : « Application mobile Atlasia Pro ». Seul le site mobile (390 px) existe. |

## 2. Écran qui fait semblant

- **Modèles WhatsApp (`/pro/parametres/modeles-whatsapp`, administrateur et managers).** Liste, écriture, envoi à Meta, état. Parcours 45. **Retiré** : les éditeurs et bibliothèques de modèles jamais affichés, les versions et l'approbation à la main.
- **Règles des dossiers (`/pro/workflow-admin`, menu Administration ; « Règles et modèles » jusqu'au 2026-12-30).** ~~L'éditeur partait d'une configuration écrite en dur et « Enregistrer » ne sauvegardait rien.~~ **Fait** : l'onglet *Règles des dossiers* part du workflow standard du type de dossier (mêmes statuts), modifie les passages permis, qui peut les faire et ce qu'ils exigent, puis publie, active, ou revient au standard (nouvelles routes `from-system/{caseType}` et `{id}/deactivate`). Le serveur refuse un statut inconnu et une activation qui laisserait des dossiers ouverts dans un statut retiré. Parcours 13. **Retiré par choix** : l'éditeur factice et ses composants (éditeur graphique, aperçu, règles et automatisations, variables, configuration en dur). La simulation et les modèles de workflow restent sans écran : ces modèles utilisent d'autres codes de statut que ceux des dossiers, et les activer laisserait tous les dossiers sans passage possible.
- **Observabilité (`/pro/observability`).** **Fait** : échecs comptés en base par jour et par code. Auparavant, le graphique des échecs par code d'erreur répartit les totaux dans le temps avec `Math.random()`. Le commentaire du code l'admet : « Simulate distribution ».

## 3. Bouton cassé sur un écran

- **Tâches : décocher une tâche faite.** L'écran appelait `POST /api/v1/tasks/{id}/uncomplete`, une route qui n'existait pas (404). **Corrigé** : nouvelle route `POST /api/v1/tasks/{id}/reopen` (retour « à faire », date de fin effacée, 409 si la tâche n'est pas terminée), testée côté API et côté écran.

## 4. Fonctions d'agence sans écran, non vendues

Pour chaque ligne, il faut choisir : construire l'écran, ou retirer la route (« retiré par choix »).

| Fonction | Routes | Frontend existant non branché |
|---|---|---|
| Domaines personnalisés | `/api/v1/custom-domains` (5) | aucun. **Bloqué** : un domaine vérifié ne sert rien — aucun routage par nom d'hôte (nginx, Cloudflare, page d'agence) n'existe. Un écran promettrait un site qui ne s'affiche pas ; il faut d'abord décider de l'hébergement (ex. Cloudflare for SaaS). |
| Export complet des données de l'agence (admin ; utile pour la loi 09-08) | `/api/v1/data-export` (4) | **Fait** : *Paramètres → Agence → Export des données*. Le fichier « prêt » était vide (toutes les collectes renvoyaient des listes vides) : il contient désormais les données de l'agence, sans secret. |
| Signature électronique (DocuSign) | `/api/v1/esignature/**` (9) | dialogue de demande et suivi de signature. **À préparer** : fonctionne avec un vrai compte DocuSign (clé d'intégration, compte, clé HMAC Connect) et des modèles de contrat déposés ; sans clé, l'envoi est refusé. |
| Circuits de validation des documents | `/api/document-workflows` (19) | historique de versions, piste d'audit |
| Commentaires et fils de discussion | `/api/comments/**` (13) | composants de fil et de recherche |
| Suggestions de réponses | `/api/v1/smart-suggestions/**` (6) | service seul |
| Requêtes et rapports personnalisés, Metabase | `/api/v1/custom-queries` (9, plateforme), `/api/v1/analytics/**` (8) | constructeur de requêtes et de rapports |
| Rapport des rappels de rendez-vous | `/api/v1/reports/appointment-reminders` (5) | aucun |
| Audit des consentements | `/api/v1/reports/consent-audit` (2) | aucun |
| Suivi de la mise en route | `/api/v1/onboarding/**` (3) | aucun (le tour guidé est local) |
| Socle des intégrations (SF-15) | `/api/v1/integrations/catalog`, `/connect`, `/connections/{id}` (+ `/sync`), `/members`, `/settings` (7) | **Fait** : *Paramètres → Intégrations*, onglets « Mes connexions » et « Agence » (lot 1.5). |
| Facturation des honoraires (SF-25, lots 2.1 et 2.4) | `/api/v1/dossiers/{id}/fee-requests`, `/api/v1/fee-requests/**`, `/api/v1/fee-payments/{id}/cancel`, `/api/v1/accounting/billing-parties`, `/api/v1/accounting/review/**`, `/api/v1/accounting/findings/{id}/resolve` | **Fait** : onglet *Facturation* du dossier et page *Comptabilité* (lot 2.4). |
| Logiciel comptable de l'agence (SF-25, lot 2.2) | `/api/v1/integrations/accounting/connection` (+ `/refresh-setup`), `/mappings` (6) | **Fait** : carte *Logiciel comptable* de l'onglet *Agence* des intégrations (lot 2.4). |
| Fournisseur d'IA de l'agence (SF-29, lots 5 et 6) | `/api/v1/integrations/llm/agency` (4) | **Fait** : *Paramètres → MCP et IA* (lecture pour le manager, écriture et retour au défaut pour l'administrateur). |

## 5. Plateforme (SUPER_ADMIN) : API sans écran, acceptable pour l'instant

Configuration système (13), limites de débit (8), provisionnement (3), marque blanche et SSL (7),
performance et caches (3), régions et réplication (5), diagnostics WhatsApp (6), latence (2),
suspension et testeurs des intégrations (6, SF-15 ; pas encore d'écran dans la console).
La console plateforme existe (`/plateforme`, SF-26) ; les modules, messages et
limites d’une agence se règlent depuis sa fiche. Les autres routes restent réservées à `SUPER_ADMIN`, sans écran. La
configuration système n’aura pas d’écran en l’état : aucun code ne lit ces valeurs (SF-26 § 9 quater).

Le fournisseur d’IA par défaut (`/api/v1/admin/llm/platform`, SF-29) a son écran : *Console → MCP et IA*.

**Connexion MCP (SF-29, lots 1 à 4)** : `/api/v1/integrations/mcp` (connexions et accès) est appelée par *Paramètres → MCP et IA*, `/api/v1/admin/mcp` par *Console → MCP et IA*. `POST /api/public/mcp` et `/api/public/mcp/platform` n'ont pas d'écran : Claude et ChatGPT les appellent.

**Applications tierces (SF-28, lot 4.4)** : `/api/v1/developer/oauth-apps` (portées, liste, création, modification, nouveau secret, suppression, `agency-access`) et `/api/v1/developer/oauth-grants` sont appelées par `pages/settings/applications-settings.component.ts` (*Paramètres → Plateforme → Applications*, ADMIN) ; `/api/v1/oauth-grants/mine` par `authorized-apps-settings.component.ts` (*Paramètres → Compte → Applications autorisées*). Service : `services/oauth-apps-api.service.ts`.

**Atlas Meeting (SF-32)** : `/pro/reunions` (à venir, passées, absences) et `/pro/reunions/:id` livrés avec le lot 2, `/pro/reunions/:id/compte-rendu` avec le lot 5, module `module.meeting` coupé par défaut. L'entrée (dans `/pro/reunions/:id`) et la salle `/pro/reunions/:id/salle` sont livrées avec le lot 4 : elles appellent `POST /api/v1/meetings/instant`, `/join`, `/{id}/end`, `/{id}/room` et `/{id}/participants/{participantId}/mute`. Le lot 6 ajoute la répétition hebdomadaire au formulaire. `POST /api/v1/webhooks/livekit` n'a pas d'écran : c'est le serveur de visio qui l'appelle.

## 6. Pas d'écran attendu

- Webhooks : Stripe, DocuSign, WhatsApp entrant, statut des modèles WhatsApp.
- API publique `/api/public/v1/**` (SF-20) : appelée par les outils de l'agence (Zapier, Make, son site) avec une clé, jamais par un écran d'Atlas. Les clés, leur portée et leur limite se règlent dans *Paramètres → Accès API*. Depuis le lot 3.2 : `POST /leads`, `POST /dossiers/{id}/notes`, `GET /dossiers/search` ; lot 3.3 : `GET /annonces`, `GET /appointments` ; lot 3.4 : `POST`, `GET /webhooks`, `DELETE /webhooks/{id}` (les abonnements créés ainsi apparaissent dans *Accès API*, marqués « Créé par un outil avec sa clé d'API »).
- `GET /api/v1/users/{id}/display-name`.
- Routes historiques en double :
  - `/api/dossiers/{id}/activities` ;
  - `/api/v1/organization-settings/**` (13), en double de `/api/v1/admin/organization/settings` ;
  - `/api/referentials` (6) et `/api/workflow-admin/referentials` (11), qu'aucun écran n'appelle ;
  - `/api/ml/**`, déjà fermé à tous.

  Ces routes en double sont à retirer quand on le décidera.
