# SF-27 Amélioration de l'IA : des propositions justifiées, des données envoyées sous contrôle, un assistant branché sur l'agence

> **Type** : TO-BE  
> **Statut** : Lots 0 à 3 écrits le 2026-12-28 (branche `feat/sf27-ia`). La section 15 dit ce qui diffère du texte d'origine et fait foi en cas d'écart.  
> **Source de vérité** : Oui (évolutions des fonctions IA décrites dans SF-10, fusion d'`ml-service` dans `brain`)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-22, sur `master` au commit `62231f3`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-10_assistants_ia.md` (fonctions IA actuelles, R-IA-01 à 05)  
- `docs/adr/0014-modele-de-conversion-dans-brain.md` (fusion d'`ml-service` dans `brain`)  
- `docs/adr/0006-donnees-apprentissage-issue-des-dossiers.md`, `docs/adr/0009-brain-et-ml-service-en-python.md`  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (réglages par agence)  
- `docs/ops/modele-de-langage.md` (fournisseurs de modèles de langage)

## 1. En bref

Aujourd'hui aucun modèle de langage n'est allumé en production : le rapprochement, la lecture des critères (par règles) et le message de proposition (texte fixe) marchent ; la lecture des photos et les clauses du compromis ne marchent pas ; l'assistant ne comprend que quelques mots-clés ; la vérification de documents renvoie un résultat simulé. Cette spec rend les propositions de l'IA justifiables, limite et journalise ce qui part chez un fournisseur, branche l'assistant sur les données de l'agence et fond `ml-service` dans `brain`. Tout reste utilisable avec l'IA générative coupée : le code retombe sur les règles.

| Lot | Contenu | État |
|---|---|---|
| 0 | Ménage : vérification simulée coupée, budget en darija et en arabe, corpus d'évaluation | Fait |
| 1 | Fondations : fusion d'`ml-service`, passerelle unique vers les modèles, journal des appels, liste blanche des champs, fournisseur traité en Europe | Fait ; aucun essai avec une vraie clé Mistral |
| 2 | Assistant et confiance : rôle Assistant IA, assistant branché, interrupteurs par agence, grille de preuves, modèle d'absences aux rendez-vous | Fait ; aucun modèle entraîné, faute de données |
| 3 | Relances : bus d'événements, file de travail de l'IA, onglet IA du dossier | Fait |

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `AGENT` (`PRO`) | Lit les propositions et leurs preuves, valide ou écarte, interroge l'assistant |
| Manager, administrateur | `MANAGER`, `ADMIN` | Allume l'IA générative et l'envoi des photos pour l'agence (ADMIN), règle les champs du rôle Assistant IA |
| Équipe Atlas | `SUPER_ADMIN` | Suit le journal des appels et les coûts par agence |
| Client final | aucun | Reçoit seulement ce que l'agent a validé (R-IA-01) |

## 3. Périmètre

**Inclus :** les améliorations A1 à A17 de la section 4, dans `brain`, le backend et l'application Angular existants.

**Exclu :**

- La corbeille et les règles de doublons par objet : hors IA, traitées par SF-31 (`SF-31_qualite_des_donnees.md`).
- Les agents créés à partir d'une phrase : pas avant l'été 2027.
- Ollama sur le serveur : le code reste, coupé (pas de carte graphique).
- Les actions d'écriture de l'assistant : lecture seule au lancement.

## 4. Exigences et parcours

### Améliorations

| # | Amélioration | Code qui la porte | Lot |
|---|---|---|---|
| A1 | Couper la vérification de documents simulée (`/api/document/verify` renvoie « DPE valide » sans rien lire, et `DocumentService` écrit `| AI_STATUS:` dans le type du fichier, ce qui casse probablement le téléchargement) | `DocumentService.java`, `brain/document/router.py` | 0 |
| A2 | Retiré (remplacé par A16) | | |
| A3 | Budget en darija et en arabe dans les règles : « melyoun », « mlyoun », formes de « ميزانية » (« ميزانيتي »), « مليون درهم » sans chiffre = 1 000 000 MAD | `brain/match/extract.py` (expression des montants, mots-clés du budget) | 0 |
| A4 | Corpus d'évaluation : environ 60 messages fictifs (français, darija latine, darija arabe, arabe) avec la réponse attendue ; il compare règles et modèles et bloque une régression en CI | `brain/tests/` | 0 |
| A5 | Passerelle unique vers les modèles (`brain/llm/`) : choix du fournisseur selon l'agence et l'environnement, délais, repli ; remplace les six boucles recopiées | `match/extract.py`, `match/pitch.py`, `match/reply.py`, `document/clauses.py`, `vision/providers.py`, `agent/router.py` | 1 |
| A6 | Journal des appels : agence, fonction, fournisseur, modèle, jetons, durée, résultat, liste des champs envoyés, jamais le contenu | nouvelle table `ai_call_log` côté backend | 1 |
| A7 | Liste blanche des champs envoyés par fonction (section 11) ; noms des personnes remplacés avant envoi et remis par le backend | `redact` (`extract.py`), `clauses.py`, `vision/providers.py` | 1 |
| A8 | Interrupteur « IA générative » par agence, coupé par défaut, et réglage à part pour l'envoi des photos, coupé par défaut | réglages agence (SF-08) | 2 |
| A9 | Grille de preuves : chaque critère ou intention porte sa citation et un type de preuve ; le code calcule le niveau | `keep_justified` (`extract.py`), `agent/router.py`, `dossier-criteria-form.component.ts` | 2 |
| A10 | Bus d'événements : un événement Spring après chaque écriture de dossier, annonce, mandat ou contact (avant, après, champs changés, agence) ; il nourrit le journal d'activité, les webhooks et la file de l'IA | `WebhookEventService.java` (méthodes jamais appelées), `ActivityEntity`, `AuditEventEntity` | 3 |
| A11 | File de travail de l'IA avec relances justifiées : table `agent_task` par agence, réservée par bail (`FOR UPDATE SKIP LOCKED`), échéance, budget, raison lisible sur le dossier | s'appuie sur A10 et `learning/NextActionScheduler.java` | 3 |
| A12 | Rôle « Assistant IA » par agence : l'IA ne lit que les objets et champs que ce rôle permet, jamais plus que l'utilisateur qui lui parle | rôles Keycloak, `AccessPolicy`, `DossierScope` | 2 |
| A13 | Onglet IA du dossier : ce que l'IA a proposé, accepté ou écarté, avec ses preuves | s'appuie sur A6 et A9 | 3 |
| A14 | Score de conversion servi par `brain` (après fusion), avec le contrôle de qualité actuel | `brain/conversion/`, `ConversionScoreService.java` | 1 |
| A15 | Fournisseur traité en Europe (Mistral, point d'accès UE) dans la passerelle, utilisé pour une agence quand le transfert vers les États-Unis n'est pas autorisé | `brain/llm/` | 1 |
| A16 | Assistant branché sur les données de l'agence, en lecture seule : chercher des dossiers, résumer un dossier, lister les biens qui correspondent, agenda du jour | `brain/agent/router.py`, `ai-agent.service.ts`, `/api/ai/agent` | 2 |
| A17 | Modèle d'absences aux rendez-vous : statut « Absent » sur le rendez-vous, export d'entraînement, route `/api/v1/model/predict/no-show` | `ModelTrainingService.java`, `AppointmentReminderScheduler.java`, `AppointmentStatus.java`, `brain/conversion/` | 2 |

### UC-IA1 — Lire les critères d'un client avec leurs preuves

- **Déclencheur :** un message ou une note arrive sur un dossier acheteur.
- **Préconditions :** aucune ; avec l'IA générative coupée, les règles seules répondent.
- **Scénario nominal :** 1. Le backend envoie les textes masqués au brain. 2. Le brain renvoie chaque critère avec sa citation et son type de preuve. 3. Le backend calcule le niveau. 4. Un critère vérifié remplit le formulaire ; un critère probable ou possible s'affiche comme suggestion.
- **Variantes et erreurs :** brain injoignable : « Lecture automatique indisponible, saisissez les critères. »
- **Exigences :** `EX-IAE-001` Le niveau d'un critère doit être calculé par le code à partir de sa preuve. `EX-IAE-002` Un critère sans citation présente dans le texte doit être écarté. `EX-IAE-003` « budget 80 melyoun », « ميزانيتي 2 مليون درهم » et « مليون درهم » doivent donner un budget avec les règles seules.

### UC-IA2 — Interroger l'assistant sur ses dossiers

- **Déclencheur :** l'agent écrit une question dans le panneau de l'assistant.
- **Préconditions :** IA générative allumée pour l'agence (A8) et rôle Assistant IA configuré (A12).
- **Scénario nominal :** 1. Le brain reçoit la question et la liste des outils. 2. Le modèle demande un outil. 3. Le backend l'exécute avec les droits de l'utilisateur et du rôle, filtre les champs selon la liste blanche et remplace les noms. 4. Le modèle répond ; le backend remet les noms avant l'affichage.
- **Variantes et erreurs :** IA générative coupée : « L'assistant est coupé pour votre agence. Votre administrateur peut l'activer dans Paramètres. » Question hors des outils : l'assistant le dit, sans inventer.
- **Exigences :** `EX-IAE-010` Un outil doit renvoyer seulement ce que l'utilisateur pourrait voir à l'écran. `EX-IAE-011` L'assistant ne doit rien créer, modifier ni envoyer. `EX-IAE-012` Chaque appel doit être journalisé (A6).

### UC-IA3 — Allumer l'IA générative pour l'agence

- **Déclencheur :** l'administrateur ouvre *Paramètres → Agence → IA*.
- **Préconditions :** annexe IA du contrat signée par l'agence.
- **Scénario nominal :** 1. L'administrateur allume l'IA générative. 2. Il allume, s'il le veut, l'envoi des photos. 3. Il règle les champs du rôle Assistant IA.
- **Exigences :** `EX-IAE-020` Les deux réglages doivent être coupés à la création d'une agence. `EX-IAE-021` Couper l'IA générative doit arrêter tout envoi au fournisseur dès la requête suivante.

### UC-IA4 — Prévoir une absence à un rendez-vous

- **Déclencheur :** le rappel de rendez-vous calcule la probabilité d'absence.
- **Scénario nominal :** 1. Le backend envoie les variables du rendez-vous au brain. 2. Le brain répond avec le modèle actif, ou 0,3 s'il n'y en a pas.
- **Exigences :** `EX-IAE-030` L'agent doit pouvoir marquer un rendez-vous « Absent ». `EX-IAE-031` Aucun modèle ne doit être activé sans passer le contrôle de qualité.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-IA-06 | Le niveau de certitude d'une proposition est calculé par le code à partir de preuves, jamais déclaré par le modèle. | `brain/match/extract.py`, `brain/agent/` |
| R-IA-07 | Chaque appel à un modèle externe est journalisé, sans son contenu. | `brain/llm/`, `ai_call_log` |
| R-IA-08 | Seuls les champs de la liste blanche de la fonction partent chez le fournisseur ; les noms de personnes sont remplacés avant envoi. | `brain/llm/`, backend avant appel |
| R-IA-09 | L'IA générative et l'envoi des photos sont coupés par défaut pour chaque agence. | réglages agence |
| R-IA-10 | L'assistant lit avec les droits de l'utilisateur et du rôle Assistant IA, et n'écrit rien de lui-même : il propose des actions, l'agent confirme chacune. | outils de l'assistant côté backend |
| R-IA-11 | Le fournisseur de développement (Cerebras) n'est jamais appelé en production. | `brain/llm/` |
| R-IA-12 | Un modèle d'apprentissage (conversion, absences) n'est activé que s'il bat le taux moyen (contrôle de qualité de l'ADR 0006). | `brain/conversion/` |

R-IA-05 de SF-10 reste vraie et se précise : coupé par défaut, par agence (R-IA-09).

## 6. Modèle de données

- `ai_call_log` : `org_id`, `user_id`, fonction, fournisseur, modèle, jetons en entrée et en sortie, durée, résultat (`ACCEPTE`, `REPLI`, `REFUS`, `ERREUR`), liste des champs envoyés, date. Pas de contenu. Migration à numéroter au moment du code.
- Réglages agence : `organization_settings.ai.generative` (`OFF` par défaut, `ON`), `organization_settings.ai.photos` (`OFF` par défaut, `ON`), `organization_settings.ai.assistantFields` (liste des champs du rôle).
- `agent_task` (lot 3) : `org_id`, `dossier_id`, échéance, priorité, budget, essais, raison, bail.
- Rendez-vous : nouvelle valeur `NO_SHOW` dans `AppointmentStatus`.
- Volume `ml_models` monté dans `brain` (ADR 0014) ; mêmes fichiers qu'`ml-service`.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | OWNER | Visiteur |
|---|---|---|---|---|---|
| Allumer l'IA générative, l'envoi des photos | Oui | Lecture | Non | Non | Non |
| Régler les champs du rôle Assistant IA | Oui | Lecture | Non | Non | Non |
| Utiliser l'assistant | Oui | Oui | Oui | Non | Non |
| Valider une suggestion de l'IA | Oui | Oui | Oui | Non | Non |
| Marquer un rendez-vous « Absent » | Oui | Oui | Oui | Non | Non |

## 8. API

| Méthode | Route | Rôle | Réponses |
|---|---|---|---|
| POST | `/api/v1/model/train`, `/api/v1/predict`, `/api/v1/predict/batch`, `/api/v1/model/rollback` (brain) | backend, clé `X-API-Key` | mêmes corps et codes qu'`ml-service` (400, 404 `NO_MODEL`, 409 `FEATURE_VERSION_MISMATCH`, 500) |
| GET | `/api/v1/model/info`, `/versions`, `/feature-importance` (brain) | backend, clé `X-API-Key` | idem |
| POST | `/api/v1/model/predict/no-show` (brain) | backend, clé `X-API-Key` | probabilité, ou 404 `NO_MODEL` (le backend garde 0,3) |
| POST | `/api/ai/agent` | `ADMIN`, `MANAGER`, `AGENT` | 200 réponse ; 403 `AI_DISABLED` si l'IA générative est coupée |
| GET, PUT | `/api/v1/settings/ai` | `ADMIN` (PUT), `MANAGER` (GET) | réglages A8 et A12 |
| GET | `/api/v1/admin/ai/usage` | `SUPER_ADMIN` | appels et jetons par agence et par fonction |

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres` → Agence → IA | Réglages IA | Interrupteurs IA générative et photos, champs du rôle Assistant IA |
| Panneau de l'assistant (toutes les pages Pro) | Assistant | Questions sur ses dossiers, réponses avec liens vers les fiches |
| `/pro/dossiers/:id` | Formulaire des critères | Critères vérifiés remplis, suggestions à valider avec leur citation |
| `/pro/dossiers/:id` (lot 3) | Onglet IA | Propositions de l'IA, acceptées ou écartées, et leurs preuves |
| Agenda | Rendez-vous | Statut « Absent » |

## 10. Notifications

Aucune nouvelle notification au client. Les relances de la file de travail (lot 3) s'affichent à l'agent sur le dossier, sans envoi automatique (R-IA-01).

## 11. Conformité et sécurité

Liste blanche des champs envoyés au fournisseur, par fonction :

| Fonction | Envoyé | Jamais envoyé |
|---|---|---|
| Critères lus dans les messages | Texte des messages avec noms, téléphones, e-mails et adresses masqués | Nom du client, numéro de dossier, CIN |
| Lecture des réponses du client | Message masqué, créneaux proposés | Nom, téléphone |
| Message de proposition | Type, ville, quartier, surface, pièces, prix, équipements, langue, canal | Adresse exacte, noms du propriétaire et de l'acheteur |
| Lecture des photos | Photos de l'annonce, seulement si l'envoi des photos est allumé | Photos de documents, photos du dossier client |
| Clauses du compromis | Points convenus, parties remplacées par « [acheteur] », « [vendeur] », « [bien] » ; les montants restent (vérifiés par R-IA-02) | Noms, CIN, adresses, références de titre foncier |
| Assistant | Question, puis résultats des outils : statut, étape, critères, budget, ville, dates de rendez-vous, références internes ; personnes remplacées par « [client 1] », « [client 2] » | Noms, téléphones, e-mails, CIN, notes libres non filtrées, documents |
| Absences aux rendez-vous, conversion, doublons | Rien : modèles locaux | Tout |

- Isolation : chaque outil de l'assistant et chaque entrée du journal portent l'`org_id` ; tests d'isolement par agence (balayage existant).
- Les fournisseurs externes figurent dans la liste des sous-traitants des pages légales et dans l'annexe IA du contrat agence.
- Le journal (A6) ne contient aucun texte du client.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-IAE-001 | EX-IAE-001 | Étant donné un modèle qui renvoie `confidence: 0.99` sans citation, quand le brain traite la réponse, alors le critère est écarté | `brain/tests/test_extract.py` |
| CA-IAE-003 | EX-IAE-003 | Étant donné « budget 80 melyoun », quand les règles seules lisent le texte, alors `budget_max` vaut 800 000 | `brain/tests/test_extract.py` |
| CA-IAE-010 | EX-IAE-010 | Étant donné un agent limité à ses dossiers, quand il demande à l'assistant les dossiers d'un collègue, alors l'outil n'en renvoie aucun | test E2E backend |
| CA-IAE-011 | EX-IAE-011 | Étant donné une question qui demande d'envoyer un message, quand l'assistant répond, alors rien n'est envoyé | test E2E backend |
| CA-IAE-020 | EX-IAE-020 | Étant donné une nouvelle agence, quand on lit ses réglages IA, alors l'IA générative et les photos sont `OFF` | test E2E backend |
| CA-IAE-021 | EX-IAE-021 | Étant donné l'IA générative coupée, quand une fonction IA est appelée, alors aucun appel au fournisseur n'est journalisé et les règles répondent | `brain/tests/` |
| CA-IAE-040 | Fusion | Étant donné les tests d'`ml-service`, quand ils tournent contre `brain/conversion/`, alors ils passent sans changement de réponse | `brain/tests/test_conversion.py` |

## 13. Indicateurs

- Part des critères proposés que l'agent garde, par niveau de preuve.
- Part des réponses retombées sur les règles (`REPLI`) par fonction.
- Jetons et appels par agence et par mois.
- Questions à l'assistant par agent actif et par semaine.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D1 | Quand fondre `ml-service` dans `brain` | Janvier 2027 (ADR 0014) | 2026-12-21 | Adel |
| D2 | Fournisseur si le transfert vers les États-Unis n'est pas autorisé | Fournisseur traité en Europe (A15) | 2026-12-21 | Adel |
| D3 | Assistant conversationnel | Branché sur les données de l'agence (A16, avec A12) | 2026-12-21 | Adel |
| D4 | IA générative pour une nouvelle agence | Coupée jusqu'à la signature de l'annexe IA | 2026-12-21 | Adel |
| D5 | Noms remplacés avant envoi | Oui | 2026-12-21 | Adel |
| D6 | Route no-show | Construire un modèle (A17) | 2026-12-21 | Adel |
| D7 | Place des lots face aux intégrations | Lots 0 à 3 avant le lancement | 2026-12-21 | Adel |
| D8 | Envoi des photos | Réglage à part, coupé par défaut | 2026-12-21 | Adel |
| Q1 | Seuil d'entraînement du modèle d'absences | Proposé, à valider : 300 rendez-vous passés dont 30 absences | | |
| Q2 | Ordre de report si le temps manque | Proposé, à valider : A13, puis A11, puis A17 (le statut « Absent » reste) | | |

## 15. Ce qui a été construit (2026-12-28)

### Décisions d'Adel du 2026-12-28

| Sujet | Décision |
|---|---|
| Atlas IA | Les cartes d'action confirmées par l'agent restent (EX-IAE-011 ne s'applique plus). Photos et fichiers joints partent seulement si l'administrateur l'a permis, par un même réglage coupé par défaut |
| Allumer l'IA | L'administrateur accepte l'annexe IA à l'écran ; Atlas garde la date, son identifiant et la version du texte |
| Noms | Remplacés avant tout envoi, même avec la clé de l'agence |
| Ce que l'IA lit | Réglage champ par champ, valable aussi pour Claude et ChatGPT branchés sur Atlas (SF-29), où les noms restent lisibles |
| Région | L'agence choisit « standard » ou « Europe ». Europe non réglée par Atlas : IA arrêtée, jamais de bascule |
| `ml-service` | Supprimé tout de suite |
| File de l'IA | Prépare critères et brouillons de relance ; rien n'est envoyé ni enregistré sans l'agent |

### Choix faits en construisant, à corriger si besoin

- Toutes les agences partent coupées, y compris celles qui ont leur propre clé.
- Sans `ATLAS_AI_ANNEX_VERSION`, l'IA ne peut pas s'allumer. Hors production, un texte provisoire est affiché comme tel. Une nouvelle version ne coupe pas une agence déjà allumée ; elle est demandée au prochain allumage.
- Tous les champs sont permis au départ ; l'écran les montre avant l'accord.
- Un propriétaire particulier n'a pas d'administrateur : pas d'IA générative, les textes fixes restent.
- Modèle d'absences : 300 rendez-vous passés dont 30 absences (Q1). File : 50 appels au modèle par jour et par agence (`atlas.ai.queue.daily-calls`).

### Écarts avec les sections 4 à 9

| Prévu | Construit |
|---|---|
| `/api/v1/settings/ai` | `GET, PUT, DELETE /api/v1/integrations/llm/agency/settings` (paquet `ai/`) |
| *Paramètres → Agence → IA* | *Paramètres → MCP et IA → IA de l'agence* |
| `/api/ai/agent` | `/api/v1/assistant/messages` ; 403 `AI_DISABLED` ou `AI_FILES_DISABLED` |
| `organization_settings.ai.photos`, `assistantFields` | `ai.generative`, `region`, `files`, `fields`, `annex` |
| `FOR UPDATE SKIP LOCKED` | Bail pris par `UPDATE` conditionnel, identique sur H2 et PostgreSQL |
| Résultats `ACCEPTE`, `REPLI`… | Voir `ai/AiCallLog` |

Niveaux de preuve (`ai/EvidenceLevel`) : **Vérifié** (phrase du client, valeur retrouvée par les règles) remplit le formulaire ; **Probable** (valeur déduite par le modèle) et **Possible** (note de l'agent, ou contredit ailleurs) attendent l'agent ; sans citation, le critère est écarté.

### Limites

- Un nom inconnu d'Atlas, tapé à la main, et le contenu d'un fichier joint ne peuvent pas être masqués : l'écran le dit.
- Restent hors du code : le texte juridique de l'annexe, l'autorisation CNDP, un essai avec une vraie clé Mistral.
