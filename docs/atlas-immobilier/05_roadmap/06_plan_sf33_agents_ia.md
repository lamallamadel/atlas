# SF-33 Agents IA : plan d'implémentation

> **Objet** : livrer la spécification SF-33 en entier, lots 0 à 8, en suivant la maquette cliquable `frontend/design-system-source/agents-ia.html` (9 écrans, 59 états, 11 rôles, 84 exigences).  
> **Statut** : proposition. Le lot 0 est fait (demandes de fusion 0.1, PR 310, et 0.2, PR 311) ; le reste est à valider.  
> **Date** : 2026-12-31.  
> **Responsable** : Adel.  
> **Sources** : `docs/atlas-immobilier/02_fonctionnel/specs/SF-33_agents_ia.md` (source de vérité), la maquette, et le dépôt lu au commit `94cafa2` de `master`.  
> **Charge** : 46 à 71 jours de travail pour les lots 0 à 8 (chiffres de SF-33 § 1), hors attentes externes.

## 1. En bref

Le plan suit les neuf lots de SF-33, dans leur ordre, et les découpe en 21 demandes de fusion. Chaque demande de fusion livre ensemble la route, l'écran et les tests, parce que la règle du dépôt refuse une route d'agence sans écran et une route d'écriture sans test.

| Jalon | Lots | Ce que l'agence ou l'équipe Atlas obtient | Charge cumulée (jours) | Semaine de fin |
|---|---|---|---|---|
| J1 Socle | 0, 1 | Passage de main écrit par le serveur ; écran Agents IA avec l'assistant du portail | 6 à 9 | S2 |
| J2 Assistant ouvert aux agences | 2 | Interrupteur par agence, plafond du jour, accueil, accord nominatif | 11 à 17 | S3 à S4 |
| J3 Agents sans attente externe | 3, 4 | Alertes de diffusion ; estimation et avis de valeur | 22 à 34 | S5 à S7 |
| J4 Suivi des leads | 5 | Plan de suivi validé en un clic, arrêts, « stop » | 30 à 46 | S6 à S10 |
| J5 Pilotage par Atlas | 6 | Assistant du portail commun piloté depuis la console, neutralité | 33 à 51 | S7 à S11 |
| J6 IA sur le portail | 7 | Assistant avec IA, jeu d'essai, portail commun puis domaine d'agence | 41 à 63 | S9 à S13 |
| J7 Textes par portail | 8 | Titres et descriptions proposés par portail | 46 à 71 | S10 à S15 |

Les jalons J1 à J7 sont propres à ce chantier : ce ne sont pas ceux de `01_roadmap_jalons.md`, et aucune date de calendrier n'est fixée (CH-022).

Les semaines comptent cinq jours de travail à plein temps sur ce chantier, sans jour férié ni attente. Trois lots dépendent d'un tiers : le lot 5 de l'approbation des modèles par Meta, le lot 7 de la CNDP, de l'avocat et d'un essai avec une clé européenne, le lot 2 de la relecture de l'arabe pour une seule exigence. Ces démarches partent avant le lot 0 (§ 4).

Quatre points sont à trancher avant de coder, parce qu'ils changent des écrans déjà maquettés : le nom de l'écran (D-AGT-06), les forfaits (D-AGT-09), le nom de l'assistant (D-AGT-18) et la façon de produire le PDF de l'avis de valeur (T-AGT-01, § 5).

## 2. Comment lire ce plan

- **Identifiants.** EX-AGT, R-AGT, CA-AGT et D-AGT sont ceux de SF-33. T-AGT désigne une décision technique que ce plan ajoute.
- **Références de maquette.** Une vue de la maquette s'écrit `#écran/état/rôle`, à la suite de `frontend/design-system-source/agents-ia.html` : `#dossier/propose/agent` est la fiche d'un dossier, plan proposé, vue par un agent. Les écrans sont `agents`, `reglages`, `relances`, `dossier`, `annonce`, `alertes`, `portail`, `plateforme`, `notifications`. Les rôles sont `admin`, `manager`, `agent`, `agent2` (collègue, pour tester « mes dossiers »), `comptable`, `support`, `owner`, `superadmin`, `moderateur`, `visiteur`, `client`.
- **Noms de classes et de fichiers nouveaux.** Ils sont proposés pour suivre les paquets existants (`portal/assistant`, `ai`, `listing`, `visits`, `platform`). Ils peuvent changer au découpage.
- **Charges par demande de fusion.** Elles répartissent la charge du lot donnée par SF-33. La somme de chaque lot est celle de SF-33.

## 3. Ce que le dépôt apporte déjà, et ce qu'il corrige dans SF-33

Constats faits dans le code au commit `94cafa2`. Ils servent de point de départ aux lots et donnent six corrections à porter dans SF-33 au lot 0.

### Existant sur lequel s'appuyer

| Besoin de SF-33 | Existant | Usage dans le plan |
|---|---|---|
| Assistant du portail sans IA (lot A0) | `backend/.../portal/assistant/PortalAssistantService`, `PortalAssistantController`, `PortalAssistantSettings` ; `frontend/src/app/pages/portail/assistant/` (`portal-assistant.component`, `assistant-answers.ts`, `assistant-understanding.ts`) ; `services/portal-assistant.service.ts` ; fusionné par les [PR 295](https://github.com/lamallamadel/atlas/pull/295) et [PR 303](https://github.com/lamallamadel/atlas/pull/303) | Base des lots 0, 2 et 7 |
| Réglages par agence | `OrganizationSettings.settings` : une seule colonne JSON, lue par section (`AiSettings.SECTION = "ai"`) | La section `agents` s'ajoute sans migration (lot 1) |
| Modules | `entitlement/Feature`, `@RequiresFeature`, `atlas.features.off-by-default` | Quatre clés `module.agent.*` (lot 1) |
| Fonctions d'IA | `ai/AiFunction` (8 valeurs), `AiCallLog`, `AiSettings`, `AiFieldFilter`, `NameMask` | Codes `PORTAL`, `ESTIMATE`, `SYNDICATION` |
| File de l'IA | `ai/AgentQueue` (`Kind.DRAFT_FOLLOW_UP`), `AgentWorker` | Le plan de suivi remplace ce brouillon (EX-AGT-072) |
| Mots d'arrêt | `portal/PortalAlertService.STOP_WORDS` : STOP, ARRET, ARRÊT, STOPPER, DESABONNER, DÉSABONNER, توقف | À étendre aux conversations de dossier (EX-AGT-068) |
| Erreur 131049 de WhatsApp | `service/WhatsAppErrorMapper` la connaît | Report de 24 heures (EX-AGT-067) |
| Repère de prix | `owner/PriceReferenceService` (`MIN_COMPARABLES = 3`, quartier puis ville) | Modèle du service d'estimation (R-AGT-18) |
| Flux des portails | `integrations/IntegrationsService`, `IntegrationFeedEntity` | Date de dernière lecture (EX-AGT-101, 105) |
| Heures de visite | `visits/VisitSettingsController` | Heures d'envoi du plan (D-AGT-19) |
| Organisation de la plateforme | propriété `atlas.portal.platform-org-id` (`ORG-001` par défaut), lue par `owner/PlatformAlertSender` | Compteurs et journal d'IA du mode `ATLAS` (EX-AGT-115) |
| Console plateforme | `platform/PlatformAction`, `SupportAccessService`, `SuspensionGuard` ; écrans `pages/plateforme/` | Lot 6, accès support, suspension |
| Menu | `frontend/src/app/layout/navigation.ts` (groupes Activité, Immobilier, Pilotage, Administration, Plateforme), testé par `layout/navigation.spec.ts` | Entrée « Agents IA » (lot 1), « Assistant du portail » (lot 6) |
| Fiche du dossier | `pages/dossiers/dossier-detail.component` : onglet `ia` déjà présent | Plan de suivi (lot 5) |
| Fiche d'annonce Pro | `pages/annonces/annonce-detail.component` : `ds-tabs` déjà présent | Onglets Estimation, Alertes, Textes (lots 3, 4, 8) |
| Composants | `design-system/primitives` (`ds-card`, `ds-badge`, `ds-switch`, `ds-tabs`, `ds-progress-bar`, `ds-dialog`, `ds-empty-state`, `ds-skeleton`, `ds-table`…) et `patterns` (`page-header`, `kpi-card`, `fact-list`, `stage-stepper`, `gauge`, `messaging-thread`, `timeline`) | Aucun composant nouveau (EX-AGT-126) |
| Tests | `PortalAssistantBackendE2ETest`, `TenantIsolationSweepBackendE2ETest`, `AccountantRightsBackendE2ETest`, `SupportAccessBackendE2ETest`, `OrganizationSuspensionBackendE2ETest`, `AgentQueueBackendE2ETest`, `MessageQuotaBackendE2ETest`, `AssistantQuotaBackendE2ETest`, `AiSettingsBackendE2ETest`, `ModeratorRightsBackendE2ETest`, `ConsentementBackendE2ETest`, `CampaignsAndCompaniesBackendE2ETest` ; Playwright `e2e/parcours/` jusqu'au numéro 49 ; faux services `faux-brain-llm.ts`, `faux-meta.ts` | Chaque CA-AGT a déjà sa classe d'accueil ; les numéros 50, 51 et 52 sont libres |

### Corrections portées dans SF-33 au lot 0

Les six corrections sont dans SF-33 depuis la demande de fusion 0.1.

| N° | Constat | Correction |
|---|---|---|
| 1 | SF-33 § 6 annonce une migration au lot 1. La section `agents` vit dans la colonne JSON existante `organization_settings.settings`. | Pas de migration au lot 1. La première migration est celle du lot 2 (`portal_assistant_day`). |
| 2 | La dernière migration est `V268`. Un autre chantier peut prendre `V269` avant celui-ci. | Ne pas réserver de numéro : prendre le premier libre le jour de la fusion. |
| 3 | SF-33 § 12 cite `navigation.service.spec.ts`. Le menu est dans `layout/navigation.ts`, testé par `layout/navigation.spec.ts` ; `services/navigation.service.ts` gère l'historique. | Remplacer le nom du test dans CA-AGT-057. |
| 4 | SF-33 § 8 prévoit `GET /valuations/{id}/pdf`. Aucune bibliothèque PDF n'apparaît dans `backend/pom.xml` ; le front a `jspdf` et `jspdf-autotable`. | Décision T-AGT-01 avant le lot 4. |
| 5 | EX-AGT-049 exige une preuve d'humain. Aucun contrôle de ce type n'apparaît dans le dépôt. | Décision T-AGT-02 avant le lot 7. |
| 6 | Entre le lot 2 et le lot 6, le portail commun n'a pas encore sa table de réglages. | L'interrupteur et le plafond du mode `ATLAS` restent des propriétés du serveur jusqu'au lot 6 (T-AGT-03). Levé le 2027-01-02 par la demande 6.1 : la table existe ; `atlas.portal-assistant.enabled` reste le coupe-circuit du serveur (T-AGT-09). |

## 4. Démarches externes à lancer avant le lot 0

Aucune de ces démarches ne demande de code. Leur délai ne dépend pas de l'équipe : elles partent en premier.

| Démarche | Pour le lot | Ce qu'il faut préparer | Fondement |
|---|---|---|---|
| Dépôt des modèles WhatsApp de suivi chez Meta, en français et en arabe, une étape par modèle | 5 | Textes des quatre étapes, catégorie de chaque modèle, variables | Hors de la fenêtre de 24 heures, seuls les modèles approuvés partent ([politique de WhatsApp Business](https://whatsappbusiness.com/policy/)) |
| Déclaration du traitement à la CNDP | 7 | Finalités, données, durées (D-AGT-08), sous-traitants | Les traitements d'IA sur des données personnelles relèvent de la loi 09-08 ([communiqué de la CNDP](https://www.cndp.ma/ia-et-protection-des-donnees-a-caractere-personnel/)) |
| Demande de transfert à l'étranger, formulaire F118, après la déclaration | 7 | Fournisseur européen, pays, garanties | Le transfert n'est accordé que si le traitement est déjà déclaré ([CNDP, transfert de données à l'étranger](https://www.cndp.ma/transfert-de-donnees-a-letranger/)) |
| Relecture par l'avocat : annexe IA, texte d'accord qui nomme l'annonceur, durées de conservation, prospection, nom « Atlas » | 2, 5, 7 | Textes de la maquette (`#portail/normal/visiteur`, case d'accord) ; D-AGT-07, 08, 18, 20 | Consentement préalable à la prospection ([fiche de la CNDP](https://cndp.ma/wp-content/uploads/2025/07/fiche_CNDP_Prospection_RT_fr.pdf)) ; autorisation pour un autre usage que celui de la collecte ([conditions de la CNDP](https://www.cndp.ma/conditions/)) |
| Confirmation de la clause de Meta sur les fournisseurs d'IA | 5 | Description du suivi des leads : l'IA est accessoire, un membre valide | [Conditions de la solution WhatsApp Business, révision du 6 mars 2026](https://www.whatsapp.com/legal/business-solution-terms/revisions/20260306) |
| Relecture de l'arabe par un locuteur natif, et liste des mots d'arrêt en darija | 2, 5 | Chaînes arabes de l'assistant et de la maquette ; D-AGT-16 | EX-AGT-047, EX-AGT-068 |
| Essai avec une clé d'un fournisseur européen | 7 | Clé, jeu d'essai du lot 7 | R-IA-07 à R-IA-11 |

Le lot 5 tient aussi compte de la limite de messages marketing par personne, qui renvoie l'erreur 131049 et demande d'attendre 24 heures ([documentation de Meta](https://developers.secure.facebook.com/documentation/business-messaging/whatsapp/templates/marketing-templates/per-user-limits)).

## 5. Décisions à prendre, et pour quand

### Décisions de SF-33

| Échéance | Décision | Ce qu'elle change dans le code ou dans la maquette |
|---|---|---|
| Avant le lot 0 | D-AGT-05 (cinquième choix du 30 décembre, à reporter) | Texte de SF-33 |
| Avant le lot 1 | D-AGT-06 (nom « Agents IA ») | Menu, palette, titres (`#agents/normal/admin`) |
| Avant le lot 1 | D-AGT-09 (forfaits et quotas) | Prérequis `PLAN`, état `#agents/forfait/admin` |
| Avant le lot 1 | D-AGT-14 (agence en essai) | Calcul de l'état des cartes |
| Avant le lot 1 | D-AGT-12 (siège et agences) | Confirmer : hors périmètre |
| Avant le lot 2 | D-AGT-10 (agence éteinte citée sur le portail commun) | `#portail/eteinte/visiteur`, réponse 409 `ASSISTANT_OFF` |
| Avant le lot 2 | D-AGT-18 (nom de l'assistant) | En-tête de la fenêtre (EX-AGT-045) |
| Avant le lot 3 | D-AGT-17, seuil de prix aberrant | Alerte `PRICE_OUTLIER` |
| Avant le lot 4 | D-AGT-13 (annonces de particuliers dans les comparables) | Requête des comparables |
| Avant la première demande du lot 4.3 | D-AGT-25 (jusqu'où aligner le repère de prix) | Lecture commune des comparables, alerte `PRICE_OUTLIER`, carte des prix du portail |
| Avant la deuxième demande du lot 4.3 | D-AGT-22 (ce que lit le particulier), D-AGT-23 (estimer depuis la demande de mandat) | Migration de `valuation`, routes de la bourse aux mandats, proposition, espace du particulier |
| Avant la troisième demande du lot 4.3 | D-AGT-21 (pourcentages), D-AGT-09 (niveau Agence pour l'estimation), D-AGT-13 (annonces de particuliers), D-AGT-14 (agence en essai), D-AGT-24 (pilotes ou tout le monde) | Version des règles, `PlanFeatures`, ligne `off-by-default` de `application.yml` |
| Avant le lot 5 | D-AGT-07 (prospection), D-AGT-11 (plan ou campagne), D-AGT-16 (mots d'arrêt), D-AGT-19 (heures d'envoi), D-AGT-20 (clause de Meta) | Étapes `OTHER_LISTINGS`, exclusion de campagne, « stop », calcul des échéances |
| Avant le lot 6 | D-AGT-17, seuil de neutralité. Arrêté le 2027-01-02 : 20 points sur 30 jours | `#plateforme/ecart/superadmin` |
| Avant le lot 7 | D-AGT-08 (conservation), D-AGT-15 (budget du mois) | Purge de `portal_conversation`, `#plateforme/budget/superadmin` |

D-AGT-01 à 04 sont décidées et appliquées telles quelles. D-AGT-13, 21, 22, 23, 24 et 25 sont décidées le 2027-01-01, telles que proposées, ainsi que D-AGT-09 et D-AGT-14 pour l'estimation du bien : elles s'appliquent au lot 4.3.

### Décisions techniques ajoutées par ce plan

| ID | Question | Proposition | Échéance |
|---|---|---|---|
| T-AGT-01 | Où produire le PDF de l'avis de valeur ? | Dans le navigateur, avec `jspdf` déjà présent, à partir de la réponse déjà masquée du serveur : pas de dépendance nouvelle, et le PDF ne peut rien contenir que le serveur n'a pas rendu. La route `/pdf` sort alors du § 8, et les parties PDF de CA-AGT-043 et 044 passent en Vitest. L'autre voie, une bibliothèque côté serveur, garde le § 8 tel quel et ajoute une dépendance à faire passer à l'analyse de sécurité. | Avant le lot 4 |
| T-AGT-02 | Quelle preuve d'humain ? | Un service de vérification déjà compatible avec le proxy de production. Ce service reçoit des données du visiteur : il entre dans la déclaration à la CNDP. | Avant le dépôt à la CNDP |
| T-AGT-03 | Comment régler le portail commun entre le lot 2 et le lot 6 ? | Propriétés du serveur (`atlas.portal-assistant.enabled`, plus une propriété de plafond), remplacées par la table `portal_assistant_settings` au lot 6. Appliquée le 2027-01-02 (migration `V282`) pour l'interrupteur et le plafond du portail commun. | Lot 2, puis lot 6 |
| T-AGT-04 | Quand ouvrir chaque clé de module ? | Les quatre clés naissent au lot 1, coupées. Chaque clé n'est ouverte à une agence qu'après la livraison de son agent IA. D'ici là, l'écran ne montre que les cartes ouvertes : c'est la vue `#agents/module1/admin`. | Lot 1 |
| T-AGT-05 | Quel numéro de migration ? | Le premier libre à la fusion (correction n° 2). | Chaque lot |
| T-AGT-06 | Quelle organisation porte le mode `ATLAS` ? | Celle de `atlas.portal.platform-org-id`, déjà utilisée pour les alertes de la plateforme. | Lot 2 |
| T-AGT-07 | Comment garder l'estimation d'un bien qui n'a pas d'annonce ? | `valuation.annonce_id` facultatif, colonne `mandate_request_id`, contrainte « l'un ou l'autre ». Le lien vers la demande est un simple identifiant, vidé quand la demande disparaît : la demande appartient au particulier, pas à l'agence. | Lot 4.3, deuxième demande |
| T-AGT-08 | Comment garantir que le repère de prix et l'estimation lisent les mêmes annonces ? | Une seule lecture des comparables, sortie de `ValuationService.candidates` et appelée par `PriceReferenceService`. | Appliquée le 2027-01-01 (lot 4.3, première demande) |
| T-AGT-09 | Que devient `atlas.portal-assistant.enabled` quand la table de réglages arrive ? | Il reste le coupe-circuit de tout le serveur (`ATLAS_PORTAL_ASSISTANT_ENABLED`, coupé en production jusqu'à la déclaration à la CNDP) ; la table ne remplace que l'interrupteur et le plafond du portail commun. Sans lui, les assistants des domaines d'agence pourraient s'ouvrir en production alors que l'assistant y est coupé pour une raison légale. Appliquée le 2027-01-02, à confirmer. | Lot 6.1 |

## 6. Ordonnancement

### Dépendances

```mermaid
flowchart LR
  EXT_AR["Relecture de l'arabe"] -.-> L2
  EXT_META["Modèles approuvés par Meta"] -.-> L5
  EXT_CNDP["CNDP, annexe IA, clé européenne"] -.-> L7
  A0["Lot A0 fait"] --> L0["Lot 0 Socle"]
  L0 --> L1["Lot 1 Écran Agents IA"]
  L1 --> L2["Lot 2 Assistant sans IA, suite"]
  L1 --> L3["Lot 3 Diffusion"]
  L1 --> L4["Lot 4 Estimation"]
  L1 --> L5["Lot 5 Suivi des leads"]
  L2 --> L6["Lot 6 Volet plateforme"]
  L2 --> L7["Lot 7 IA du portail"]
  L6 --> L7
  L3 --> L8["Lot 8 Textes par portail"]
```

### Ordre retenu et règles d'échange

L'ordre nominal est celui des numéros : 0, 1, 2, 3, 4, 5, 6, 7, 8. Trois règles permettent de ne jamais attendre :

1. Si les modèles ne sont pas approuvés par Meta à la fin du lot 4, le lot 6 passe avant le lot 5. Appliquée le 2027-01-02 : aucune approbation de Meta n'est connue à la fin du lot 4, le lot 6 est commencé avant le lot 5.
2. Si la relecture de l'arabe n'est pas rendue pendant le lot 2, seule la dernière demande de fusion du lot (2.3) attend ; les lots 3 et 4 commencent.
3. Le lot 7 ne commence pas sans le récépissé de la CNDP, l'annexe IA relue et l'essai avec la clé européenne. S'il manque une pièce, le lot 8 passe avant lui : il s'appuie sur l'accord d'IA de SF-27 (`AiSettings`), déjà dans le code, et ne sert qu'aux agences qui l'ont donné.

### Charges

| Lot | Contenu | Charge (jours) | Cumul (jours) | Attend |
|---|---|---|---|---|
| 0 | Spécification, codes, passage de main écrit par le serveur | 2 à 3 | 2 à 3 | Les décisions D-AGT-05 et 06 |
| 1 | Écran Agents IA | 4 à 6 | 6 à 9 | D-AGT-09, 14 |
| 2 | Assistant du portail, suite sans IA | 5 à 8 | 11 à 17 | Relecture de l'arabe (2.3 seulement) |
| 3 | Diffusion | 5 à 8 | 16 à 25 | Personne |
| 4 | Estimation | 6 à 9 | 22 à 34 | Personne ; T-AGT-01 |
| 4.3 | Estimation : cas du particulier, ouverture du module | 3,5 à 5,5 | Ajouté le 2027-01-01, hors du cumul de départ | Personne : décisions arrêtées le 2027-01-01 ; T-AGT-01 reste à confirmer, l'ouverture est faite sans elle |
| 5 | Suivi des leads | 8 à 12 | 30 à 46 | Meta, avocat |
| 6 | Volet plateforme | 3 à 5 | 33 à 51 | Personne |
| 7 | IA du portail, jeu d'essai | 8 à 12 | 41 à 63 | CNDP, annexe IA, clé européenne |
| 8 | Titres et descriptions par portail | 5 à 8 | 46 à 71 | Personne |

## 7. Les lots

Chaque lot se termine par les contrôles communs du § 8. Les lignes « Fini quand » n'ajoutent que ce qui est propre au lot.

### Lot 0 — Socle : spécification, codes, passage de main écrit par le serveur (2 à 3 jours)

- **But.** Mettre SF-33 et la maquette dans le dépôt, et fermer l'écart le plus risqué du lot A0 : le texte du dossier vient aujourd'hui du navigateur.
- **Exigences.** EX-AGT-037, EX-AGT-038. Le lot reprend sans les changer EX-AGT-030 à 033, 035 et 036, faites au lot A0.
- **Règles.** R-AGT-06, R-AGT-08, R-AGT-09.
- **Maquette.** `#dossier/propose/agent`, onglet « Fil » : résumé d'une phrase, critères, échanges, mention « Texte saisi par le visiteur ». Vues de droits : `#dossier/propose/agent2` (dossier d'un collègue, refusé), `#dossier/propose/owner` (visiteur transmis sur son annonce), `#dossier/propose/comptable` (refusé), `#dossier/propose/support` (lecture seule).
- **Serveur (fait, PR 311).** `PortalAssistantService.HandoffRequest` : le champ `transcript` (40 lignes libres de 600 caractères) laisse la place à `steps`, 40 étapes typées au plus. Une étape porte l'annonce concernée et, soit une question (`QUESTION`, avec son sujet : prix, surface, quartier, équipements, autres informations, adresse, négociation, visite), soit un texte saisi (`TEXT`, 600 caractères au plus). Les critères de recherche restent dans `criteria`. `HandoffText.write` écrit lui-même les phrases de l'assistant à partir des sujets et des champs publiés de l'annonce, met chaque texte saisi sur une ligne derrière « Texte saisi par le visiteur », et écarte toute étape qui porte sur une autre annonce que celle choisie. Un `transcript` encore envoyé est ignoré.
- **Écran (fait, PR 311).** `portal-assistant.component.ts` et `services/portal-assistant.service.ts` envoient les étapes au lieu des lignes : les questions choisies, les textes saisis sur l'annonce ouverte, jamais une phrase de l'assistant ni une phrase de recherche. Quand le visiteur ouvre une autre annonce, ses questions sont de nouveau proposées. Le fil du dossier affiche le texte tel que le serveur l'a écrit, sans changement d'écran dans le CRM.
- **Documents.** `specs/SF-33_agents_ia.md` avec les six corrections du § 3 ; `specs/README.md` ; `02_regles_metier.md` (R-AGT-01 à 28) ; `00_nomenclature_codes.md` (codes du § 6 de SF-33) ; maquette dans `frontend/design-system-source/` (§ 10) ; `05_roadmap/02_backlog_mvp_execution.md` et `03_registre_changements.md`.
- **Tests.** CA-AGT-016, CA-AGT-017 dans `PortalAssistantBackendE2ETest` ; `PortalAssistantServiceTest` pour la reconstruction du texte ; `portal-assistant.component.spec.ts` pour le nouveau corps. CA-AGT-010, 011, 012, 014 et 015, écrits au lot A0, restent verts.
- **Demandes de fusion.** 0.1 Documents et maquette (0,5 à 1 jour), PR 310. 0.2 Passage de main écrit par le serveur (1,5 à 2 jours), PR 311.
- **Reste après le lot.** La fenêtre dit encore « cette conversation » au visiteur : texte à revoir au lot 2, avec la relecture de l'arabe.
- **Fini quand.** Un corps qui contient « Assistant : prix négocié » ne produit aucune parole de l'assistant dans le dossier, et une conversation sur deux annonces ne laisse dans le dossier que la seconde.

### Lot 1 — Écran Agents IA (4 à 6 jours)

- **But.** Donner à l'administrateur un seul endroit pour allumer, éteindre, régler et essayer chaque agent IA, avec le premier agent réel : l'assistant du portail du lot A0.
- **Exigences.** EX-AGT-001 à 010, EX-AGT-020, 021, 113, 120, 122, 124, 127 ; début de EX-AGT-121 et 126.
- **Règles.** R-AGT-01, R-AGT-23, R-AGT-24, R-AGT-25.
- **Maquette.**
  - `#agents` dans ses onze états : `normal`, `eteint`, `attente`, `forfait`, `quota`, `suspendue`, `lecture`, `module1`, `module`, `chargement`, `erreur`.
  - Rôles : `admin` (tout), `manager` (lecture, sans interrupteur), `agent` et `comptable` (refus), `support` (lecture seule, bandeau d'accès support).
  - `#reglages/normal/admin` pour l'assistant du portail : onglets « Réglages », « Essai », « Historique ». L'onglet « Jeu d'essai » est livré au lot 7.
  - Dialogue de confirmation à l'extinction ; l'allumage est immédiat, comme dans la maquette (corrigé le 2026-12-31).
- **Serveur.**
  - `entitlement/Feature` : `module.agent.portal`, `module.agent.follow_up`, `module.agent.valuation`, `module.agent.syndication`, bloquées côté API et ajoutées à `atlas.features.off-by-default`.
  - Paquet `agents/` : `AgentKey`, `AgentState`, `AgentBlocker`, lecture et écriture de la section `agents` de `organization_settings.settings` (`enabled`, `ai`, `settings`, `changedAt`, `changedBy`, `changedByName`), relue en base à chaque appel comme `AiSettings`.
  - Calcul de l'état : `ON`, `ON_NO_AI`, `OFF`, `WAITING`, `BLOCKED`, à partir des prérequis `MODULE_OFF`, `PLAN`, `AI_ANNEX`, `WHATSAPP_NOT_LINKED`, `TEMPLATE_NOT_APPROVED`, `AI_QUOTA`, `READ_ONLY`, `SUSPENDED`.
  - Routes : `GET /api/v1/agents` (ADMIN, MANAGER), `PUT /api/v1/agents/{key}` (ADMIN ; 200 avec l'état En attente quand il manque un prérequis que l'agence peut lever ; 409 `AGENT_BLOCKED` sans rien écrire quand le forfait n'inclut pas l'agent IA), `POST /api/v1/agents/{key}/preview` (rien n'est écrit).
  - Audit : un événement par allumage, extinction et changement de réglage.
  - Consommation du mois : requêtes d'IA et messages, lus dans les services de quota existants, avec le plafond de `PlanLimits`.
  - `PortalAssistantService.config` lit l'interrupteur de l'agence en mode `AGENCY` ; la propriété du serveur reste le coupe-circuit général.
- **Écran.**
  - `pages/agents-ia/agents-ia.component` (route `/pro/agents-ia`, chargée à la demande, `RoleGuard` ADMIN et MANAGER) : `ds-page-header`, une `ds-card` par agent IA ouvert et une pour Atlas IA, `ds-badge` d'état, trois chiffres sur 7 jours en `kpi-card`, lien « À traiter », `ds-switch`, `ds-progress-bar` de consommation, `ds-skeleton` au chargement, `ds-empty-state` en erreur.
  - `pages/agents-ia/agent-settings.component` (route `/pro/agents-ia/:key`) : `ds-tabs`, formulaire de réglages, aperçu qui réutilise `portal-assistant.component` en mode essai avec le bandeau « Essai : rien n'est envoyé, aucun dossier n'est créé. »
  - `layout/navigation.ts` : entrée « Agents IA », groupe Administration, icône `sparkle`, visible de l'administrateur et du manager quand au moins une clé de module est ouverte ; même libellé dans la palette de commandes.
- **Tests.** Nouveau `AgentsBackendE2ETest` : CA-AGT-001, 002, 003, 005, 007, 008, 055 (refus de l'équipe Atlas), 057, 063. `AssistantQuotaBackendE2ETest` : CA-AGT-005. `SupportAccessBackendE2ETest` : CA-AGT-055. `agents-ia.component.spec.ts` : CA-AGT-001. `layout/navigation.spec.ts` : CA-AGT-057. Parcours 51 `51-agents-ia.spec.ts` : écran, allumage, aperçu en arabe sur le domaine de l'agence (CA-AGT-063), axe en clair et en sombre (CA-AGT-061). CA-AGT-004 et CA-AGT-062 demandent un plan de suivi : ils sont écrits au lot 5.
- **Demandes de fusion.** 1.1 Clés de module, états, routes de lecture et d'écriture, écran des cartes, menu (2,5 à 3,5 jours). 1.2 Réglages, aperçu, historique, parcours 51 (1,5 à 2,5 jours).
- **Avancement au 2026-12-31.** 1.1 écrite : les quatre clés, le paquet `agents/`, les deux routes, l'audit, la consommation, l'interrupteur de l'agence lu par `PortalAssistantService.config`, l'écran des cartes et l'entrée du menu. Tests écrits : `AgentsBackendE2ETest` (CA-AGT-001, 002, 003, 007, 055, 057, plus le forfait, la lecture seule, la suspension et l'étanchéité entre deux agences), `AssistantQuotaBackendE2ETest` (CA-AGT-005), `agents-ia.component.spec.ts`, `layout/navigation.spec.ts`. Trois écarts avec ce plan, à confirmer : les trois chiffres et le « à traiter » de chaque carte sont rendus vides jusqu'au lot de leur agent IA, faute de compteur ; ils s'affichent dans une liste compacte et non dans trois `kpi-card`, trop larges pour une carte de 340 px ; le niveau Agence est exigé pour le suivi des leads et l'estimation (proposition de D-AGT-09). 1.1 fusionnée le 2026-12-31 (PR 313).
- **Avancement au 2027-01-01.** 1.2 écrite : `AgentPreviewService` et `POST /api/v1/agents/{key}/preview` (lecture seule, exemptée du garde de lecture seule), `GET /api/v1/agents/{key}/history` (route ajoutée à ce plan), nom de l'auteur gardé dans la trace d'audit ; page `/pro/agents-ia/{agent}` (`agent-settings.component`, onglets « Réglages », « Essayer », « Historique »), `agent-portal-trial.component`, mode essai de `portal-assistant.component`, liens « Essayer » et « Régler » des cartes. Tests écrits : `AgentPreviewBackendE2ETest` (CA-AGT-008, 063, droits, lecture seule, suspension, module coupé), `AgentsBackendE2ETest` (historique), `agent-settings.component.spec.ts`, `agent-portal-trial.component.spec.ts`, `portal-assistant.component.spec.ts` (mode essai), parcours `51-agents-ia.spec.ts` (CA-AGT-001, 002, 003, 008, 061, 063). Écarts avec ce plan, à confirmer : l'essai ne couvre que l'assistant du portail (409 pour les trois autres, sans lien « Essayer ») ; le passage de main ne s'essaie que sur une annonce de l'agence ; les coordonnées saisies ne sont pas envoyées au serveur ; l'équipe Atlas n'essaie pas ; l'onglet « Réglages » n'a ni plafond ni langues avant le lot 2, ni interrupteur de l'IA ni jeu d'essai avant le lot 7. Lot 1 terminé à la fusion de 1.2.
- **Fini quand.** Une agence sans réglage voit ses agents IA éteints ; un manager lit sans pouvoir allumer ; un aperçu avec passage de main ne laisse ni dossier, ni message, ni consentement.

### Lot 2 — Assistant du portail, suite sans IA (5 à 8 jours)

- **But.** Ouvrir l'assistant agence par agence, le borner, le mettre sur l'accueil et rendre l'accord nominatif.
- **Exigences.** EX-AGT-034 (côté serveur), EX-AGT-039 à 046, EX-AGT-114, EX-AGT-047 (relecture de l'arabe).
- **Règles.** R-AGT-04, R-AGT-05, R-AGT-07, R-AGT-27.
- **Maquette.**
  - `#portail` pour `visiteur`, états `normal`, `aucun`, `indisponible`, `plafond`, `eteinte`, sur les trois pages (accueil, recherche, fiche), dans les deux modes (`ATLAS`, `AGENCY`), en français et en arabe, version sans IA.
  - `#reglages/normal/admin` pour l'assistant du portail : interrupteur de l'agence et plafond du jour.
  - Signalement fait depuis la conversation, reçu dans `#plateforme/normal/moderateur`.
  - `#notifications/normal/agent` et `#notifications/normal/owner` : « Visiteur transmis par l'assistant ».
- **Serveur.**
  - Migration : table `portal_assistant_day` (`org_id`, `day`, `conversations`, `handoffs`, unique `(org_id, day)`), sans donnée personnelle ; l'organisation de la plateforme porte le mode `ATLAS` (T-AGT-06).
  - `POST /api/v1/portal/assistant/conversations` : 204, ou 429 `ASSISTANT_DAILY_CAP`.
  - `handoff` : 409 `ASSISTANT_OFF` avec le renvoi au formulaire de contact quand l'agence de l'annonce est éteinte, suspendue ou en lecture seule.
  - `PortalPublicController` : sur un domaine d'agence, la recherche est bornée à ses annonces par le serveur, d'après le domaine servi (`CustomDomainService`).
  - Accord : texte versionné qui nomme l'agence, ou « le particulier qui publie cette annonce » ; la preuve garde la version (`ConsentementService`).
  - Doublons : une seconde demande du même visiteur sur la même annonce complète le dossier ouvert, selon SF-31 (`PublicLeadService`).
  - Signalement : passe par la route de signalement existante, vers la file du modérateur.
- **Écran.** `portail-home.component` monte l'assistant ; en-tête « Assistant du portail » ou « Assistant de [agence] », suivi de « automatique, sans IA » ; « Être recontacté(e) » visible à chaque étape dès qu'une annonce est choisie ; badge « Vérifié Atlas » cité seulement s'il est porté ; « Signaler cette annonce » ; rappel « Ne payez rien avant d'avoir visité le bien. » ; affichage de droite à gauche en arabe.
- **Tests.** `PortalAssistantBackendE2ETest` : CA-AGT-013, 018, 019, 021, 022. `ModeratorRightsBackendE2ETest` et `portal-assistant.component.spec.ts` : CA-AGT-023. `OrganizationSuspensionBackendE2ETest` : partie `config` de CA-AGT-059. Parcours 52 `52-assistant-portail.spec.ts` : CA-AGT-020, 021, 024, 061 (le numéro 50, prévu d'abord, a été pris par `50-pieces-attendues.spec.ts`).
- **Demandes de fusion.** 2.1 Interrupteur par agence, plafond du jour, recherche bornée par le serveur, `ASSISTANT_OFF` (2 à 3 jours). 2.2 Accueil, en-tête, accord nominatif et sa version, doublons, badge, signalement (2 à 3,5 jours). 2.3 Arabe relu, parcours 52, axe à 390 px de droite à gauche (1 à 1,5 jour).
- **Avancement au 2027-01-01.** 2.1 écrite : migration `V271` (`portal_assistant_day`, colonne `on_day` car `DAY` est réservé sous H2), `PortalAssistantDays` (jour du Maroc, ouverture comptée par une mise à jour conditionnelle), `POST /api/v1/portal/assistant/conversations` avec son propre seau de limitation par adresse, `ASSISTANT_OFF` au passage de main, plafond de l'agence dans `agents.PORTAL.settings.dailyCap` (`PUT /api/v1/agents/portal`, audit et historique `DAILY_CAP`), plafond du portail commun dans `atlas.portal-assistant.daily-cap`, chiffres « Conversations » et « Visiteurs transmis » de la carte ; à l'écran, la fenêtre compte sa première ouverture, cherche par la route de l'assistant, renvoie au formulaire de contact, et l'onglet « Réglages » règle le plafond. Tests écrits : `PortalAssistantBackendE2ETest` (CA-AGT-013, 018, 019, particulier, plafond par agence, agence suspendue, en lecture seule ou sans module), `AgentsBackendE2ETest` (réglage, valeurs refusées, droits), `OrganizationSuspensionBackendE2ETest` (partie `config` de CA-AGT-059), `RateLimitFilterTest`, `portal-assistant.component.spec.ts`, `agent-settings.component.spec.ts`, et une étape de plus au parcours 51 (l'administrateur règle le plafond, relu auprès du serveur et dans l'historique). Écarts avec ce plan, à confirmer : la recherche bornée est une route propre à l'assistant (`GET /api/v1/portal/assistant/annonces`) et non `PortalPublicController`, dont la recherche générale reste commune sur un domaine d'agence ; une route de plus, `GET /api/v1/portal/assistant/annonces/{id}/handoff`, dit à la fenêtre si l'annonceur reçoit, pour renvoyer au formulaire avant de demander des coordonnées ; le plafond atteint coupe aussi `config` ; une annonce de particulier n'a pas d'interrupteur ; les langues du réglage attendent 2.3.
- **Avancement au 2027-01-01, suite.** 2.2 commencée par l'accueil et l'en-tête (EX-AGT-041 et 045) : `app-portal-assistant` monté sur `portail-home`, et sur `agency-page` seulement quand `config` répond `AGENCY` avec la clé de cette agence (la page d'une agence est l'accueil de son domaine propre, `agencyDomainGuard`) ; en-tête « Assistant du portail » ou « Assistant de [agence] », puis « automatique, sans IA » ou « avec IA » selon `config.ai`. Vu dans un navigateur et corrigé : la fenêtre passait sous le bandeau de l'accueil (niveau `--ds-z-overlay` au lieu de `--ds-z-raised`), le bouton cachait la dernière ligne du pied de page à 390 px (le pied de page lui laisse la place), et « appartement à Tanger » tapé sans annonce ouverte ne lançait pas la recherche (`namesProperty`, ville de la phrase gardée). Aucun changement côté serveur, aucune migration. Tests écrits : `portail-home.component.spec.ts`, `agency-page.component.spec.ts`, `portal-assistant.component.spec.ts` (en-tête en français et en arabe, recherche tapée) ; parcours 51 relu (nom de la fenêtre). Restent pour 2.2 : « Être recontacté(e) » à chaque étape (EX-AGT-044), accord nominatif et sa version (EX-AGT-042), doublons (EX-AGT-043), badge et signalement (EX-AGT-046, 114). Écarts avec ce plan, à confirmer : la page d'agence porte l'assistant sur son domaine propre ; la règle de recherche tapée n'était pas prévue ; le message d'accueil garde « d'Atlas » (D-AGT-18).
- **Avancement au 2027-01-01, suite de 2.2.** « Être recontacté(e) » à chaque étape et accord nominatif (EX-AGT-044 et 042). Fenêtre : dès qu'une annonce est choisie, le bouton reste sous les choix de la recherche guidée (acheter ou louer, ville, budget, pièces) et parmi ceux des résultats ; il laisse la place à « Ouvrir le formulaire de contact » quand l'annonceur ne reçoit pas par l'assistant ; « rappelez-moi » tapé au milieu d'une recherche ouvre le passage de main. Case d'accord : « J’accepte d’être recontacté(e) par [agence]… », ou « le particulier qui publie cette annonce ». Serveur : `ConsentProof.assistantContact` écrit le texte de la preuve, version `ASSISTANT_CONTACT_V1`, en français ou en arabe ; le corps du passage de main porte `consentVersion`, et une autre version que celle en vigueur reçoit 400 `CONSENT_TEXT_OUTDATED` sans rien garder ; `PublicLeadService.createLead` accepte la case montrée, les autres formulaires gardent `PUBLIC_CONTACT_V1`. Aucune migration : la preuve est dans `meta` du consentement, comme depuis SF-31. Vu dans un navigateur et corrigé : un choix survolé en thème sombre n'avait que 4,35 pour 1 de contraste. Tests écrits : `PortalAssistantBackendE2ETest` (CA-AGT-021 : agence, arabe, particulier, version refusée), `portal-assistant.component.spec.ts` (chaque étape, milieu de recherche, sans annonce, domaine d'une autre agence, formulaire à la place, case en français et en arabe, page à recharger). Restent pour 2.2 : doublons (EX-AGT-043), badge et signalement (EX-AGT-046, 114). Écarts avec ce plan, à confirmer : le serveur refuse une version de case qu'il ne connaît pas (le plan demandait seulement de la garder) ; après l'envoi, le bouton ne revient qu'au menu de l'annonce ; le formulaire de contact de la fiche ne nomme pas encore l'annonceur ; les quatre nouvelles phrases arabes partent à la relecture de 2.3 ; le texte attend l'avocat.
- **Avancement au 2027-01-01, doublons de 2.2.** EX-AGT-043 écrite, côté serveur seulement : `PublicLeadService.createOrCompleteLead` cherche le dossier ouvert du visiteur sur la même annonce par la recherche de doublons de SF-31 (`DossierService.checkForDuplicates` : téléphone sous toutes ses écritures, puis e-mail, dans l'agence de l'annonce) ; la demande s'ajoute au fil du dossier (`CLIENT_REQUEST`, `event` `LEAD_MERGED`) avec sa preuve d'accord, la fiche n'est pas changée, ce qui diffère est écrit dans la demande, celui qui suit le dossier est notifié. Pas de nouvelle distribution ni de nouvel accusé de réception ; `handoffs` ne compte pas une demande qui complète ; les mêmes mots reçus deux fois en dix minutes ne sont écrits qu'une fois. La réponse reste 201 `RECEIVED`, identique. Aucune migration, aucun changement à l'écran. Tests écrits : `PortalAssistantBackendE2ETest` (CA-AGT-022, cinq tests). Restent pour 2.2 : badge et signalement (EX-AGT-046, 114). Écarts avec ce plan, à confirmer : la règle ne vaut que pour l'assistant, pas pour le formulaire de contact de la fiche ni la réservation de visite ; la fiche du dossier n'est pas complétée d'office ; la notification et la fenêtre de dix minutes n'étaient pas au plan ; deux envois simultanés ne sont pas séparés par un verrou.
- **Avancement au 2027-01-01, fin de 2.2.** Badge, rappel et signalement (EX-AGT-046, 114). Fenêtre : après le bonjour, « Cette annonce porte le badge « Vérifié Atlas » : Atlas a vérifié l'annonceur. » pour l'annonce d'une agence vérifiée seulement (`carriesAtlasBadge`, même règle que `ListingVerificationService.badge`) ; « Vérifié Atlas » dans les résultats de recherche qui le portent ; « Ne payez rien avant d'avoir visité le bien. » au-dessus du formulaire de passage de main ; choix « Signaler cette annonce » dans le menu de l'annonce, ou phrase tapée (« signaler », « arnaque », en arabe aussi), qui ouvre un motif à choisir. Le signalement part par `POST /api/v1/portal/annonces/{id}/reports` avec `origin` `ASSISTANT` : ni commentaire, ni e-mail, ni conversation. Il n'est pas gardé parmi les étapes transmises à l'annonceur. Serveur : migration `V274` (`annonce_report.origin`, `LISTING` par défaut, contrainte sur les deux valeurs), `origin` facultatif dans la requête (400 `ORIGIN_INVALID` sinon), rendu dans la file du modérateur et dans la liste de l'agence. Écrans : « Venu de la conversation » ou « Venu de la fiche » sur chaque signalement, pour le modérateur et pour l'agence. En essai, rien n'est envoyé. Tests écrits : `ReportedListingsBackendE2ETest` (deux tests), `AnnonceReportBackendE2ETest`, `portal-assistant.component.spec.ts` (douze tests), `signalements.component.spec.ts`, `annonce-reports-panel.component.spec.ts` (CA-AGT-023). Écarts avec ce plan et la maquette, à confirmer : motifs de la fiche et non ceux de la maquette ; motif choisi dans la fenêtre et non dans un dialogue ; tests rangés dans `ReportedListingsBackendE2ETest`, où sont ceux de la file, et non dans `ModeratorRightsBackendE2ETest` ; « Signaler l'annonce » reste écrit en arabe « الإبلاغ », mot déjà en place sur la fiche, au lieu de « التبليغ » de la maquette. Reste 2.3.
- **Avancement au 2027-01-01, 2.3.** Langues du réglage, arabe relu, parcours 52 (EX-AGT-047 ; CA-AGT-020, 021, 023, 024, 061). Serveur : `settings.arabic` accepté par `PUT /api/v1/agents/portal` (vrai par défaut, 400 `AGENT_SETTINGS` pour une autre valeur), historique `ARABIC_ON` et `ARABIC_OFF`, audit ; `config` rend `languages` (`fr` et `ar` sur le portail commun, selon le réglage sur le domaine d'une agence) ; l'essai rend `fr` en mode `AGENCY` quand l'arabe est retiré. Fenêtre : `AssistantI18n` force le français, de gauche à droite, dans une page restée en arabe, polices et alignement compris. Écran : bloc « Langues » de l'onglet « Réglages » (« Français » coché et figé, « Arabe, de droite à gauche »), enregistré avec le plafond ; l'essai dit que l'arabe est décoché. Arabe : cinq textes corrigés, « cette conversation » remplacée en français et en arabe par ce que le dossier reçoit, genres de bien reconnus en arabe alignés sur le français, `SF-33_relecture_arabe.md` pour le relecteur. Parcours : `52-assistant-portail.spec.ts` (visiteur en français depuis l'accueil, puis en arabe à 390 px de droite à gauche, axe en clair et en sombre, signalement et dossier relus auprès du serveur), parcours 51 complété par le réglage des langues ; `atlas.portal-assistant.enabled` vrai dans le profil `e2e-h2-mock`. Reste hors de cette demande : la relecture par un locuteur natif, qui conditionne l'ouverture en production.
- **Fini quand.** Sur le domaine de l'agence A, aucune annonce de B ne sort, même si l'écran ne passe pas le filtre ; la troisième fenêtre du jour, pour un plafond de 2, reçoit 429.

### Lot 3 — Diffusion : contrôle de qualité, surveillance des flux, alertes (5 à 8 jours)

- **But.** Dire à l'agence ce qui ne va pas dans une annonce avant et après son envoi aux portails, sans jamais la modifier.
- **Exigences.** EX-AGT-100 à 105.
- **Règles.** R-AGT-22, et R-AGT-01 pour les actions.
- **Maquette.**
  - `#alertes` dans ses quatre états (`normal`, `vide`, `chargement`, `eteint`), rôles `admin`, `manager`, `agent` (ses annonces), `comptable` (refus).
  - `#annonce`, onglet « Alertes » : corriger, dépublier, ignorer avec un motif obligatoire.
  - Carte « Diffusion des annonces » de `#agents/normal/admin` et ses réglages.
  - `#notifications/normal/agent` : « Alerte de diffusion grave ».
- **Serveur.**
  - Migration : table `listing_alert` (`annonce_id`, `kind`, `severity`, `status`, `ignore_reason`, `detected_at`, `closed_at`, `closed_by`), une alerte ouverte par `(annonce_id, kind)`.
  - Contrôle à la publication et à la modification, sans IA : champs exigés par chaque portail, photos, doublons, prix hors de la fourchette du quartier (seuil de D-AGT-17, fourchette de `PriceReferenceService`).
  - Contrôle de nuit : flux non lu depuis 48 heures (`IntegrationFeedEntity`), bien vendu ou loué encore publié, 30 jours sans demande.
  - Routes : `GET /api/v1/listing-alerts?status&annonceId`, `POST /api/v1/listing-alerts/{id}/ignore` (400 `ALERT_REASON_REQUIRED`). Corriger et dépublier appellent les routes existantes de `AnnonceService`.
  - Clé `module.agent.syndication` ouverte aux agences à la livraison.
- **Écran.** Liste triée par gravité dans `pages/annonces/` (`ds-table`, `ds-badge`, `ds-empty-state` « Aucune alerte de diffusion. ») ; onglet « Alertes » de `annonce-detail.component` ; l'écran affiche la date de dernière lecture du flux et rien d'autre sur ce que le portail en a fait.
- **Tests.** Nouveau `ListingAlertBackendE2ETest` : CA-AGT-048, 049, 050, 051. Spec Vitest de l'écran : CA-AGT-065. Règle d'invariant : une seule alerte ouverte par annonce et par nature.
- **Demandes de fusion.** 3.1 Table, contrôles à la publication, routes, onglet « Alertes » (2,5 à 4 jours). 3.2 Contrôle de nuit, liste des alertes, notification, carte de l'écran Agents IA (2,5 à 4 jours).
- **Fini quand.** Aucune alerte ne change le statut d'une annonce ; ignorer sans motif répond 400 ; un agent ne lit que les alertes de ses annonces.
- **Avancement au 2027-01-01, 3.1.** Écrite. Serveur : migration `V275` (`listing_alert`, une alerte ouverte par annonce et par nature tenue par une clé unique sur `open_slot`, même agence que l'annonce par clé étrangère composée) ; paquet `listingalert/` : `ListingAlertRules` (règles pures : photos, champs vides des flux de l'agence, doublon dans l'agence, prix hors fourchette), `ListingAlertChecker` (contrôle après la validation de chaque écriture d'annonce : création, modification, suppression, modification groupée, changement de statut, ajout et retrait de photo ; seulement si l'agent de diffusion est allumé ; alerte créée, mise à jour ou refermée, jamais l'annonce), `ListingAlertService` et `ListingAlertController` (`GET /api/v1/listing-alerts`, `POST /api/v1/listing-alerts/{id}/ignore`) ; `PriceReferenceService.districtReferenceFor` rend la fourchette du quartier seul. Écran : onglet « Alertes » de `annonce-detail.component`, avec le nombre d'alertes à traiter, `annonce-listing-alerts-panel.component` (gravité, constat, bouton qui mène à la correction, « Ignorer »), `listing-alert-ignore-dialog.component` (motif obligatoire, 300 caractères), alertes ignorées gardées à l'écran avec leur motif et leur auteur, note quand l'agent est éteint, note pour l'agent devant l'annonce d'un collègue ; l'onglet n'existe pas quand le module est coupé. Tests : `ListingAlertBackendE2ETest` (15), `ListingAlertRulesTest` (10), quatre fichiers Vitest, parcours 54 (le contrôle part pour de bon après l'écriture ; axe en clair et en sombre, 390 px). Écarts avec ce plan : pas de règle dans `DataInvariants`, la base refuse elle-même une seconde alerte ouverte (un test le prouve) ; « Dépublier » et l'ouverture de la clé du module passent en 3.2 ; le seuil de prix est une propriété en attendant D-AGT-17 ; `MISSING_FIELD` relève les champs vides du flux, faute de liste des exigences des portails dans le dépôt.
- **Avancement au 2027-01-01, 3.2.** Écrite. Serveur : migration `V276` (`listing_alert.annonce_id` facultatif et colonne `portal` pour l'alerte de flux, contrainte qui lie la nature à sa cible, table `listing_check`) ; `ListingAlertNightJob` (3 h 30), `ListingAlertChecker.night` (flux non lu depuis 48 heures, bien conclu encore publié, 30 jours sans demande, et les contrôles de 3.1 rejoués sur chaque annonce publiée, donc le prix des voisines) ; le bien conclu est l'annonce choisie à « Conclure la vente » ; `ListingAlertNotifier` (« Alerte de diffusion grave », in-app, une fois par alerte, à l'agent de l'annonce et à la direction) ; l'alerte de flux se clôt dès que le portail relit le flux ; `GET /api/v1/listing-alerts` rend aussi la dernière lecture de chaque flux ; `AgentsService` rend les trois chiffres et le « à traiter » de la carte ; la publication date l'annonce ; `module.agent.syndication` sort des modules coupés par défaut. Écran : onglet « Alertes de diffusion » de `/pro/annonces` (`listing-alerts-list.component` : dernière lecture des flux, alertes par gravité, annonce, agent, action, « Ignorer », états vide, éteint, chargement, échec), « Dépublier » avec confirmation (`listing-alert-unpublish.service`, transition existante) dans la liste et dans l'onglet de la fiche, lien « Voir les alertes » sur la carte, bloc « Ce qu’il contrôle » dans les réglages. Tests : `ListingAlertNightBackendE2ETest` (12), `ListingAlertRulesTest` (14), `ListingAlertNightJobTest` (1), huit fichiers Vitest, parcours 55 (le contrôle de nuit passe pour de bon, toutes les cinq secondes dans le profil des parcours ; notification, liste, lecture du flux, dépublication relue auprès du serveur et dans le flux ; axe en clair et en sombre, 390 px). Écarts avec ce plan : pas de cases « Flux surveillés » ; les chiffres ne mènent pas chacun à une liste ; « Dépublier » réutilise le motif de suspension `OWNER_PAUSE` ; la liste est faite de `ds-card` et de listes, pas d'un `ds-table`, pour tenir à 390 px.
- **Reste après le lot 3.** D-AGT-17 (seuil de prix) ; un motif de suspension propre au bien vendu ou loué, si la nomenclature doit le dire ; le détail de chaque chiffre de la carte (EX-AGT-005).

### Lot 4 — Estimation : calcul, masquage, fiabilité, PDF (6 à 9 jours)

- **But.** Donner à l'agent une fourchette défendable avant un rendez-vous de mandat, sans rien montrer d'un autre annonceur.
- **Exigences.** EX-AGT-080 à 090 ; EX-AGT-123 pour l'argumentaire.
- **Règles.** R-AGT-02, R-AGT-18, R-AGT-19, R-AGT-20, R-AGT-21.
- **Maquette.**
  - `#annonce`, onglet « Estimation », dans ses huit états : `normal` (fiabilité Bonne), `moyenne`, `faible` (élargi à la ville), `insuffisant` (moins de trois comparables, « Élargir à la ville »), `surface` (surface manquante), `ecarte` (texte de l'IA écarté), `sansia`, `eteint`.
  - Rôles : `admin`, `manager`, `agent`, `agent2` (bien d'un collègue), `comptable` (refus), `owner` (repère de prix seul, sans PDF ni texte de l'IA), `support` (lecture seule).
  - Aperçu du PDF aux couleurs de l'agence ; réglages de l'agent IA (version des règles).
- **Serveur.**
  - Migration : table `valuation` (bien ou description, `scope`, `low`, `median`, `high`, `price_per_m2`, `comparables_count`, `reliability`, `rules_version`, `comparables` en JSON réduit, `pitch`, `pitch_by_ai`) ; les chiffres sont nuls ensemble sous trois comparables.
  - Service d'estimation sur le modèle de `PriceReferenceService` : annonces publiées de même type et de même transaction, une par bien, du quartier puis de la ville, de 12 mois au plus ; corrections de surface, d'étage et d'état par des règles fixes et versionnées ; fiabilité calculée par le code.
  - Masquage : un comparable d'un autre annonceur ne sort que sous la forme quartier, surface, prix au m². Le masquage se fait dans l'objet de réponse, pas dans l'écran.
  - Argumentaire : texte sans IA par défaut ; avec IA, fonction `ESTIMATE`, et rejet du texte s'il contient un montant absent du calcul ou le nom ou la référence d'un autre annonceur.
  - Routes : `POST /api/v1/annonces/{id}/valuations`, `GET /api/v1/valuations/{id}`, et le PDF selon T-AGT-01.
  - Le particulier garde son repère de prix et reçoit 403 sur ces routes.
- **Écran.** Onglet « Estimation » de `annonce-detail.component` : formulaire de confirmation, fourchette en `fact-list`, fiabilité en `ds-badge`, liste des comparables, mention « Calculé sur des prix affichés, pas sur des prix de vente. », bouton du PDF.
- **Tests.** Nouveau `ValuationBackendE2ETest` : CA-AGT-041 à 047. Spec Vitest de l'écran : CA-AGT-044. Règle d'invariant : chiffres nuls ensemble. Routes ajoutées au balayage d'isolement.
- **Demandes de fusion.** 4.1 Calcul, règles versionnées, fiabilité, masquage, routes, onglet « Estimation » (3,5 à 5 jours). 4.2 Argumentaire avec son garde-fou, PDF, cas du particulier (2,5 à 4 jours).
- **Fini quand.** La réponse faite à l'agence A et le PDF ne contiennent ni le nom, ni la référence, ni le lien, ni l'identifiant d'une annonce de B ; une estimation relue le lendemain est identique, même si un comparable a été retiré.
- **Avancement au 2027-01-01, 4.1.** Écrite. Serveur : migration `V277` (`valuation` : le bien confirmé, la zone, les chiffres, la fiabilité, la version des règles, les corrections et les comparables en JSON ; chiffres et fiabilité nuls ensemble sous trois comparables, fiabilité liée à la zone, même agence que l'annonce par clé étrangère composée, suppression avec l'annonce) ; paquet `valuation/` : `ValuationRules` (règles pures, version 1 : quartiles du prix au m², corrections de surface, d'étage et d'état, fiabilité, arrondis), `ValuationService` (comparables lus hors du filtre d'agence puis réduits : annonces publiées de même type et de même transaction, en dirhams, de 12 mois au plus, une par bien, l'annonce de l'agence d'abord ; une annonce d'un autre annonceur ne garde que le quartier, la surface et le prix au m², dans la réponse comme dans la base ; agent limité à « mes dossiers »), `ValuationController` (`GET` et `POST /api/v1/annonces/{id}/valuations`, `GET /api/v1/valuations/{id}`), `ValuationFigures` ; `AgentsService` rend « Estimations » et « Sans chiffre » sur 7 jours. Écran : onglet « Estimation » de `annonce-detail.component`, `annonce-valuation-panel.component` (formulaire « Le bien » prérempli depuis l'annonce, fourchette, prix au m², fiabilité, « Corrections appliquées », tableau des comparables avec « Votre agence » et « Autre annonceur », mention sur les prix affichés, état sans chiffre et « Élargir à la ville », note quand l'agent est éteint, note pour l'agent devant l'annonce d'un collègue) ; bloc « Calcul » des réglages de l'agent IA ; l'onglet n'existe pas quand le module est coupé. Tests : `ValuationBackendE2ETest` (12), `ValuationRulesTest` (9), une estimation marquée dans le balayage d'isolement entre agences, trois fichiers Vitest, parcours 56 (clair, sombre, 390 px). La règle « chiffres nuls ensemble » est une contrainte de la table, prouvée par un test qui tente l'écriture. La route `GET /api/v1/annonces/{id}/valuations` s'ajoute à celles du plan : l'écran en a besoin pour la dernière estimation et le préremplissage.
- **Avancement au 2027-01-01, 4.2.** Écrite. Service d'IA : `match/valuation_pitch.py` et `POST /api/match/argumentaire-estimation` (le modèle reçoit les seuls chiffres du calcul et la consigne de n'en écrire aucun autre). Serveur : migration `V278` (`valuation.pitch_rejection`, contrainte qui lie le texte au chiffre et interdit un texte écarté « rédigé par l'IA », table `valuation_pdf` liée à l'estimation par clé étrangère composée) ; `AiFunction.ESTIMATE` ; `ValuationPitch` (règles pures : texte d'Atlas, corps envoyé au modèle, garde-fou qui refuse tout nombre absent du calcul, un montant en toutes lettres, le nom d'une autre agence lue pour le calcul ou d'un portail, un lien, une adresse électronique, un téléphone, un texte trop long) ; `ValuationService` (texte écrit une fois avec le calcul ; IA appelée seulement si l'agence a allumé l'IA de l'agent et n'a coupé ni « Annonces » ni « Prix » ; texte d'Atlas recalculé à la lecture pour une estimation antérieure) ; `GET /api/v1/valuations/{id}/pdf` (contenu de l'avis : estimation masquée, titre de l'annonce, en-tête de l'agence) et `POST /api/v1/valuations/{id}/pdf` (trace du téléchargement) ; `AgentsService` rend « Avis de valeur en PDF » sur 7 jours. Écran : carte « Argumentaire » du panneau d'estimation (« Texte sans IA » ou « Rédigé par l’IA à partir du calcul », motif quand le texte de l'IA a été écarté), bouton « Aperçu de l’avis de valeur en PDF », `valuation-pdf-dialog.component` (aperçu fait du même objet que le fichier), `utils/valuation-pdf.ts` (contenu de l'avis, réduction au Latin-1), `valuation-pdf.service.ts` (`jspdf` et `jspdf-autotable` : logo, couleur de l'agence, fourchette, texte, comparables, mention) ; libellé « Argumentaire d’estimation » dans la consommation de l'IA. Tests : `ValuationPitchBackendE2ETest` (14), `ValuationPitchTest` (11), `test_valuation_pitch.py`, estimation chiffrée, argumentaire et trace de PDF marqués dans le balayage d'isolement, quatre fichiers Vitest, parcours 56 étendu (argumentaire, aperçu en clair, en sombre et à 390 px, fichier téléchargé et relu, chiffre de la carte). Le parcours a fait corriger deux défauts avant la demande de fusion : une agence sans nom enregistré faisait échouer la fabrication du fichier (l'aperçu le dit maintenant et le fichier sort sans en-tête d'agence) ; l'aperçu défilait sans pouvoir être atteint au clavier (les deux tableaux prennent le focus). Deux routes `/pdf` au lieu d'une : la lecture sert l'aperçu sans gonfler le chiffre, l'écriture compte le téléchargement.
- **Reste après le lot 4.** Repris dans le lot 4.3 ci-dessous : cas du particulier, ouverture de `module.agent.valuation`, D-AGT-21 et D-AGT-13. Restent hors du lot 4.3 : l'interrupteur « Utiliser l'IA » et le jeu d'essai de l'agent (EX-AGT-023, lot 7), d'ici là l'IA de l'argumentaire ne s'allume que par l'API ; T-AGT-01 à confirmer.

### Lot 4.3 — Estimation : cas du particulier et ouverture du module (3,5 à 5,5 jours)

Préparé le 2027-01-01, après lecture du dépôt au commit `29fc621`. Les demandes 4.3.1 et 4.3.2 sont faites le 2027-01-01. La demande 4.3.3 est coupée en deux le même jour : l'essai sans IA et les garde-fous sont faits ; l'ouverture par défaut est faite par une demande de fusion à part, fusionnée le même jour à la demande d'Adel, sans attendre la semaine des agences pilotes prévue par D-AGT-24. Les décisions du lot sont arrêtées le même jour, telles que proposées : D-AGT-13, 21, 22, 23, 24, 25, et D-AGT-09 et 14 pour l'estimation.

- **But.** Qu'un particulier et l'agence qui lui répond ne lisent pas deux fourchettes pour le même bien ; que l'agence chiffre le bien d'un particulier avant le rendez-vous de mandat, sans attendre une annonce ; que l'estimation soit ouverte aux agences, avec un retour arrière sans perte.
- **Exigences.** EX-AGT-091 à 099, EX-AGT-128 ; EX-AGT-082, 085, 089 et 090 restent vraies.
- **Règles.** R-AGT-29, R-AGT-30, R-AGT-31 ; R-AGT-20, R-AGT-23, R-IA-01.
- **Critères.** CA-AGT-066 à 075 ; CA-AGT-074 est sans objet tant que les pourcentages ne changent pas.
- **Ce que le dépôt fait aujourd'hui.**
  - Le particulier lit un repère de prix (`GET /api/v1/owner/properties/{id}/price-reference`, carte « Repère de prix » et fenêtre de demande de mandat) : quartiles des prix affichés, quartier puis ville à partir de trois annonces, sans IA, sans PDF. Il reçoit 403 sur les routes d'estimation (CA-AGT-047, fait).
  - Ce repère et l'estimation ne lisent pas les mêmes annonces : quartier de l'annonce, ancienneté de 12 mois, devise, orthographes du type de bien (SF-33, écarts connus).
  - Dans la bourse aux mandats, l'agence saisit à la main « Estimation basse » et « Estimation haute » de sa proposition ; le particulier les lit sans mention. L'estimation d'Atlas exige une annonce (`valuation.annonce_id`).
  - Les annonces de particuliers sont dans les comparables, réduites comme celles d'une autre agence ; aucun test ne le vérifie, et le nom d'un particulier n'est pas dans la liste des noms refusés à l'IA.
  - Le module est coupé par la liste `atlas.features.off-by-default` ; l'estimation est au niveau Agence dans `PlanFeatures` ; une agence en essai a toutes les fonctions ; l'agent IA est éteint tant que l'administrateur ne l'allume pas.
- **Maquette.** `frontend/design-system-source/agents-ia.html` ne montre pas la demande de mandat. À ajouter avant la deuxième demande, avec les composants existants (`ds-fact-list`, `ds-badge`, `ds-button`, `ds-input`) : la réponse de l'agence à une demande de mandat avec le bloc d'estimation, dans les états `normal`, `insuffisant`, `eteint` et `forfait` ; la proposition lue par le particulier, avec et sans la mention du calcul. Rôles : `admin`, `manager`, `agent`, `comptable` (refus), `owner`, `support`.
- **Demande 4.3.1 — Une seule lecture des comparables (1 à 1,5 jour).** Faite le 2027-01-01 : `ComparableReader`, appelé par `ValuationService`, `PriceReferenceService.compute` et `districtReferenceFor`. D-AGT-25 appliquée (repère de prix et alerte de prix alignés, carte des prix du portail à part).
  - Serveur : lecture commune des comparables (T-AGT-08), appelée par `ValuationService` et par `PriceReferenceService.compute` et `districtReferenceFor` ; le repère de prix garde son repli sur la ville, ses arrondis et sa forme de réponse. Noms des particuliers lus pour le calcul ajoutés à la liste du garde-fou de l'argumentaire.
  - Écran : aucun changement de texte ; les montants de certains repères changent.
  - Tests : CA-AGT-069 et 070 dans `SharedComparablesBackendE2ETest` ; `DemoSeedBackendE2ETest`, `ListingAlertBackendE2ETest` et `ListingAlertNightBackendE2ETest` relus, puisque l'alerte de prix passe par la même lecture. Deux tests d'alerte posaient des annonces voisines en euros, que l'alerte ne compte plus : leurs données sont passées en dirhams, et un test dit que des voisines en euros ne donnent pas d'alerte de prix.
  - Effet sur les données en place : un repère de prix ou une alerte de prix qui s'appuyait sur des annonces de plus de 12 mois, en euros, ou dont le type n'était pas écrit lettre pour lettre peut changer de montant, ou ne plus avoir les trois annonces qu'il lui faut. Rien n'est réécrit en base : une alerte de prix ouverte se clôt au contrôle suivant de l'annonce si la fourchette a disparu.
- **Demande 4.3.2 — Estimer le bien d'une demande de mandat (2 à 3 jours).** Faite le 2027-01-01 : migration `V279`, `ValuationMandateRequestController`, bloc « Estimation » de la bourse aux mandats (`marketplace-valuation.component`), mention sous la fourchette dans l'espace du particulier, parcours 57, écran « Bourse aux mandats : estimation d'une demande » de la maquette. Écarts avec ce qui était prévu : une colonne `subject_kind` porte la nature de l'estimation, parce qu'une estimation de demande dont la demande a disparu n'a plus ni annonce ni demande ; le bloc est un composant à part, posé au-dessus de « Votre proposition » ; « agent limité à ses dossiers » est sans objet, une demande n'a pas d'agent attitré ; aucun texte ne passe par les fichiers de langue du portail.
  - Serveur : migration au premier numéro libre (T-AGT-07, `V279` aujourd'hui) ; `GET` et `POST /api/v1/marketplace/requests/{id}/valuations`, sous `module.agent.valuation` et `module.mandate_marketplace` ; le droit de lire la demande est celui de la bourse aux mandats ; la proposition dit si sa fourchette vient du calcul ; le lien vers la demande se vide quand elle disparaît.
  - Écran : bloc « Estimation » dans `marketplace-answer.component`, bouton « Reprendre la fourchette » ; mention sous la fourchette dans `owner-request.component` et `owner-accept-dialog.component` ; textes du portail ajoutés aux fichiers de langue s'ils passent par l'espace du particulier.
  - Tests : nouveau `ValuationMandateRequestBackendE2ETest` (autorisé puis relu, corps refusé 400, comptable et particulier 403, autre agence 404, lecture seule 402, module coupé 403, agent IA éteint 409, deux demandes identiques gardent deux estimations ; « agent limité à ses dossiers » : à trancher au démarrage, selon que la demande ou la proposition porte un agent attitré ; sans objet, le cas s'écrit en commentaire) ; règle d'invariant « une annonce ou une demande » avec le test qui prouve qu'elle détecte ; routes ajoutées au balayage d'isolement ; specs Vitest des trois composants ; parcours 57 (l'agence estime et envoie, le particulier lit la proposition, état relu par l'API, axe en clair et en sombre, 390 px).
- **Demande 4.3.3 — Ouverture (0,5 à 1 jour).** Coupée en deux le 2027-01-01, pour que la correction de l'essai passe avant la première agence pilote (étape 1 de l'ouverture pas à pas).
  - Première partie, faite le 2027-01-01 : arrêt `AI_TRIAL` dans `AgentsService` et `AgentBlocker` (estimation du bien seulement, l'agent IA reste allumé sans IA) ; phrase et lien « Voir les forfaits » de la carte ; CA-AGT-072, 073 et 075 dans `ValuationPitchBackendE2ETest` ; `AgencyStates.paying` pour poser une agence qui paie un niveau donné. Aucune migration, aucune route nouvelle, rien ne change pour une agence dont le module est coupé.
  - Seconde partie, faite le 2027-01-01 à la demande d'Adel, sans la semaine de pilotes prévue par D-AGT-24 ; T-AGT-01 reste à confirmer : `module.agent.valuation` retiré de la liste de `application.yml` ; `EntitlementDefaultsTest` ; CA-AGT-071 dans `EntitlementDefaultsTest` et `ValuationBackendE2ETest` ; `infra/README.md` dit quoi faire de `ATLAS_FEATURES_OFF_BY_DEFAULT`.
  - Ce qui était prévu, pour mémoire :
  - Serveur : `module.agent.valuation` retiré de la liste de `application.yml` ; `EntitlementDefaultsTest` mis à jour ; les règles restent en version 1 (D-AGT-21) ; une agence en essai n'obtient pas l'IA de l'argumentaire (EX-AGT-128, `AgentsService`) ; commentaire de `PlanFeatures` et texte de la maquette qui disent encore « proposition de D-AGT-09 » mis à jour.
  - Tests : CA-AGT-071, 072, 073, 075.
  - Documents : SF-33 (lot 4.3 fait, T-AGT-04 appliquée à l'estimation), SF-08, registre des changements, journal.

**Frontières par acteur.**

| Acteur | Ce qu'il peut faire | Ce qu'il ne lit jamais | Vérifié par |
|---|---|---|---|
| Administrateur de l'agence (`ADMIN`) | Allume l'agent IA ; estime une annonce ou une demande de mandat lisible par l'agence ; reprend la fourchette dans la proposition ; télécharge l'avis de valeur | Le nom, la référence, le lien ou l'identifiant de l'annonce d'un autre annonceur, agence ou particulier | CA-AGT-043, 066, 070 |
| Manager (`MANAGER`) | Comme l'administrateur, sans allumer ni régler | Idem | CA-AGT-003, 066 |
| Agent (`AGENT`) | Estime ses annonces, et les demandes de mandat que l'agence peut lire (proposition, à vérifier au démarrage) | Idem ; l'estimation de l'annonce d'un collègue quand « mes dossiers » s'applique | CA-AGT-066, test du lot 4.1 |
| Comptable (`ACCOUNTANT`) | Rien | Tout : 403 | CA-AGT-058, 066 |
| Particulier (`OWNER`) | Lit son repère de prix ; lit la fourchette des propositions qu'il reçoit | Les comparables, la fiabilité, l'argumentaire, l'avis de valeur, l'identifiant de l'estimation ; 403 sur les routes d'estimation | CA-AGT-047, 068 |
| Autre agence | Estime la même demande de son côté si elle peut la lire | L'estimation de l'agence A : 404 ; une demande directe adressée à A : 404 | CA-AGT-066 |
| Équipe Atlas (`SUPER_ADMIN`) | Ouvre ou coupe le module, pour tout le serveur ou pour une agence ; n'allume jamais l'agent IA d'une agence | Les estimations d'une agence hors accès support | CA-AGT-055, 071, 073 |
| Accès support | Lit l'estimation et le contenu de l'avis de valeur ; toute écriture répond 403 | — | CA-AGT-055 |
| Modérateur, visiteur, client | Rien de l'estimation ; la carte des prix du portail ne change pas | Tout | CA-AGT-058 |
| Agence en lecture seule ou suspendue | Lecture seule : relit ses estimations, 402 sur le calcul ; suspendue : tout est refusé | — | CA-AGT-059, test du lot 4.1 |

Ce qui passe d'une organisation à l'autre : les annonces publiées, lues pour le calcul et réduites au quartier, à la surface et au prix au m² ; le bien d'une demande de mandat, copié dans l'estimation de l'agence sans le nom, les coordonnées ni le titre foncier du particulier ; la fourchette, du calcul de l'agence à la proposition lue par le particulier, sur un clic d'un membre.

**Ouverture du module, pas à pas.**

1. Décisions arrêtées le 2027-01-01 (D-AGT-09 et 14 pour l'estimation, D-AGT-13, 21 et 24). Reste à confirmer T-AGT-01. La correction de l'essai sans IA (EX-AGT-128) est faite le 2027-01-01 : elle est fusionnée avant l'ouverture par défaut.
2. Pilotes (étape prévue par D-AGT-24, non faite : l'ouverture par défaut est fusionnée le 2027-01-01 à la demande d'Adel) : l'équipe Atlas ouvre le module à deux ou trois agences dans la console (une ligne `feature_flag` par agence, sans déploiement). L'administrateur de chacune allume l'agent IA. Compter 30 secondes avant que l'ouverture se voie.
3. Lecture, à faire après l'ouverture faute de semaine de pilotes : part des estimations sans chiffre, argumentaires écartés (`pitch_rejection`), avis de valeur téléchargés, ligne « Argumentaire d’estimation » de la consommation d'IA.
4. Ouverture par défaut : la seconde partie de la demande 4.3.3, fusionnée le 2027-01-01. Vérifier avant le déploiement si le serveur de production définit `ATLAS_FEATURES_OFF_BY_DEFAULT` : elle remplace la liste, il faut alors en retirer la clé aussi.
5. Ce que voit une agence après l'ouverture : la carte « Estimation du bien » à l'état Éteint, ou à l'arrêt avec « Agence » au niveau Essentiel ; l'onglet « Estimation » de la fiche d'annonce, qui dit que l'agent IA est éteint ; aucun calcul et aucun appel à un modèle tant que l'administrateur n'a rien allumé.
6. Retour arrière : remettre la clé dans `ATLAS_FEATURES_OFF_BY_DEFAULT` (sans nouvelle version du code), ou couper le module pour une agence dans la console. Les routes répondent 403 `FEATURE_DISABLED`, la carte et l'onglet disparaissent, les estimations et la trace des PDF restent (CA-AGT-073).

- **Fini quand.** Le repère de prix d'un particulier et l'estimation d'une agence rendent les mêmes montants pour le même bien sans correction ; l'agence A estime le bien d'une demande de mandat et le particulier ne lit que la fourchette et la mention ; une agence sans ligne `feature_flag` a le module ouvert et l'agent IA éteint ; une agence au niveau Essentiel reçoit 403 `PLAN_UPGRADE_REQUIRED` ; module coupé puis rouvert, rien n'a été perdu.
- **Hors du lot.** L'interrupteur « Utiliser l'IA » et le jeu d'essai (lot 7) ; l'entrée « Estimer » depuis la fiche d'un bien de l'agence sans annonce ; des listes pour la ville et le quartier ; un PDF en arabe ; la carte des prix du portail (D-AGT-25).

### Lot 5 — Suivi des leads : plan, validation, arrêts, « stop » (8 à 12 jours)

- **But.** Remplacer le brouillon de relance isolé par un plan daté que l'agent valide une fois, et qui s'arrête de lui-même.
- **Exigences.** EX-AGT-060 à 075, EX-AGT-125 ; fin de EX-AGT-006, 008 et 009.
- **Règles.** R-AGT-11 à R-AGT-17, R-AGT-01, R-AGT-02.
- **Maquette.**
  - `#relances` dans ses quatre états (`normal`, `vide`, `manager`, `eteint`), rôles `admin`, `manager`, `agent`, `comptable`.
  - `#dossier`, onglet « IA », dans ses seize états : `propose`, `actif`, `manager`, `reponse`, `stop`, `visite`, `membre`, `etape`, `clos`, `bloque`, `modele`, `retenu`, `quota`, `prospection`, `termine`, `eteint`.
  - Rôles : `agent`, `agent2` (404 sur le plan d'un collègue), `manager`, `admin`, `comptable` (refus), `owner` (aucun plan), `support` (lecture seule).
  - `#reglages/normal/admin` pour le suivi des leads : nombre d'étapes, délais, canaux.
  - `#notifications` : « Plan de suivi à valider », « Plan arrêté par stop ou par la limite de WhatsApp », message reçu par le `client`.
- **Serveur.**
  - Migration : tables `follow_up_plan` et `follow_up_step` ; un seul plan `PROPOSED` ou `ACTIVE` par dossier ; `position` de 1 à 4.
  - Cycle de vie : `PROPOSED` → `ACTIVE` → `DONE` ; `PROPOSED` → `DISMISSED` ; `ACTIVE` → `STOPPED` ; `ACTIVE` ↔ `PAUSED`.
  - Proposition : quand l'agent IA est allumé, `AgentWorker` crée un plan au lieu du brouillon `DRAFT_FOLLOW_UP` ; éteint, le brouillon revient.
  - Validation : `POST /api/v1/follow-up-plans/{id}/validate` passe par les routes d'envoi habituelles (`OutboundMessageService`) : consentement, lecture seule, validation du manager. Valider ne donne aucun droit de plus.
  - Envoi : chaque étape part à son heure, pendant les heures d'ouverture de l'agence (D-AGT-19), à l'heure du Maroc ; hors de la fenêtre de 24 heures, seulement avec un modèle approuvé dans la langue du client (`AutomaticTemplates`), sinon par le canal suivant permis, sinon l'étape est sautée avec sa raison.
  - Arrêts : réponse du client, visite prise, changement d'étape, clôture, arrêt demandé, arrêt par un membre, agence bloquée ; la cause est écrite dans le dossier.
  - « Stop » : `WhatsAppMessageProcessingService` reprend les mots d'arrêt de `PortalAlertService`, complétés par D-AGT-16 ; il arrête tous les plans du contact dans l'agence, retire l'accord du canal et en garde la trace.
  - Erreur 131049 : report d'au moins 24 heures sans compter dans les quatre messages ; après deux reports, l'étape est sautée.
  - Quota de messages : chaque étape compte ; quota épuisé, le plan passe `PAUSED`.
  - Campagnes : un contact qui a reçu une étape dans les 7 jours est écarté de la relance de campagne, et le bilan le compte (`CampaignMessageService`).
  - Réponse du client : l'IA propose une réponse dans l'onglet « IA » (`AiProposals`) ; rien ne part seul.
  - Routes : `GET /api/v1/follow-up-plans?status`, `GET /api/v1/dossiers/{id}/follow-up-plan`, `PUT /api/v1/follow-up-plans/{id}/steps/{position}`, `POST …/validate`, `POST …/stop`, `POST …/dismiss`.
- **Écran.** `relances.component` : section des plans à valider. Onglet `ia` de `dossier-detail.component` : étapes en `stage-stepper`, texte modifiable, accord qui permet chaque étape, validation en un clic, cause d'arrêt, réponse proposée. Le code du plan est à placer dans un composant à part, pour ne pas alourdir la fiche du dossier.
- **Tests.** Nouveau `FollowUpPlanBackendE2ETest` : CA-AGT-006, 028 à 037, 040, 060. `AgentQueueBackendE2ETest` : CA-AGT-028. `ConsentementBackendE2ETest` : CA-AGT-035. `CampaignsAndCompaniesBackendE2ETest` : CA-AGT-038. `MessageQuotaBackendE2ETest` : CA-AGT-039. `OrganizationSuspensionBackendE2ETest` : fin de CA-AGT-059. Spec Vitest de l'onglet « IA » : CA-AGT-062. Parcours 51 complété : CA-AGT-004. Parcours 60 `60-plan-de-suivi.spec.ts` (le numéro 53 a été pris entre-temps), complété en 5.2 et 5.3 avec `faux-meta.ts` : proposition, modification, validation, réponse du client, arrêt ; CA-AGT-061. Règle d'invariant : un seul plan ouvert par dossier.
- **Demandes de fusion.** 5.1 Tables, cycle de vie, proposition à la place du brouillon, lecture dans « Relances et visites » et dans le dossier, écarter (2,5 à 3,5 jours). 5.2 Validation, modification, heures d'ouverture, modèles et canal suivant, quota et pause, validation du manager (3 à 4,5 jours). 5.3 Causes d'arrêt, « stop », erreur 131049, exclusion des campagnes, réponse proposée, réglages, notifications, parcours 52 (2,5 à 4 jours).
- **Fini quand.** Aucun message n'est en file avant la validation ; « stop », « arrêt » ou « توقف » arrête les plans du contact dans l'agence sans toucher ceux d'une autre agence ; le plan n'envoie jamais plus de quatre messages sans réponse.
- **Avancement au 2027-01-02, 5.1.** Écrite. Serveur : migration `V284` (`follow_up_plan`, `follow_up_step` ; un plan ouvert par dossier tenu par la clé unique `open_key` ; colonnes ajoutées au modèle prévu : `silent_since`, `delay_days`, `stopped_by`, `stopped_by_name`), paquet `followup/` (`FollowUpPlans`, `FollowUpPlanController`), quatre modèles au catalogue (`lead_follow_up_1`, `lead_follow_up_2`, `lead_other_listings`, `lead_follow_up_last`, français et arabe), `AgentWorker` qui propose le plan à la place du brouillon quand l'agent IA travaille et l'écarte à la clôture du dossier, chiffre « Plans proposés » et « À traiter » de la carte, `FollowUpPlan` ajouté au garde « mes dossiers ». Routes : `GET /api/v1/follow-up-plans?status&mine`, `GET /api/v1/dossiers/{id}/follow-up-plan`, `POST /api/v1/follow-up-plans/{id}/dismiss`. Écran : `app-follow-up-plan-card` (frise `ds-stage-stepper`, canal, accord, modèle et texte de chaque étape) en tête de l'onglet « IA », section « Plans de suivi à valider » de `relances.component`, confirmation avant d'écarter. Tests : `FollowUpPlanBackendE2ETest` (12 cas : CA-AGT-028, 029 pour le refus à l'agent limité, 036 pour la proposition, autre agence, comptable, lecture seule, module coupé, rejeu), deux règles d'invariant et leurs preuves, specs Vitest (CA-AGT-062), parcours 60 sur l'agence `PARC-SUIVI` (seed `db/e2e/V905`, passage des clients silencieux toutes les cinq secondes dans le profil des parcours). Écarts avec la maquette : ni « Valider le plan » ni « Voir et modifier » avant 5.2. Reste pour 5.2 : validation, modification, échéances et heures d'ouverture, envoi, canal suivant, quota, validation du manager, `TEMPLATE_NOT_APPROVED` attaché aux modèles du plan. À ne pas allumer en production avant 5.2 : un plan proposé ne peut qu'être lu ou écarté.

### Lot 6 — Volet plateforme : portail commun, neutralité, journal (3 à 5 jours)

- **But.** Donner à l'équipe Atlas le pilotage du portail commun et la preuve que l'assistant ne favorise aucune agence.
- **Exigences.** EX-AGT-110, EX-AGT-111, EX-AGT-112.
- **Règles.** R-AGT-26.
- **Maquette.** `#plateforme` dans ses quatre états (`normal`, `budget`, `ecart`, `eteint`) ; rôles `superadmin` (tout), `moderateur` (file des signalements, pas ce réglage), `admin` (refus). Ouverture et fermeture d'un accès support depuis la ligne d'une agence. `#notifications/normal/superadmin` : « Écart de neutralité au-delà du seuil ».
- **Serveur.**
  - Migration : table `portal_assistant_settings`, une ligne (`enabled`, `daily_cap`, `monthly_budget`, `changed_by`), qui remplace les propriétés du serveur (T-AGT-03) pour l'interrupteur et le plafond du portail commun ; le coupe-circuit du serveur reste (T-AGT-09).
  - Routes : `GET` et `PUT /api/v1/admin/portal-assistant` (PUT journalisé par `@PlatformAction`), `GET /api/v1/admin/portal-assistant/neutrality?days`.
  - Neutralité : par agence, part des visiteurs transmis rapportée à sa part d'annonces sur les mêmes recherches, sur 30 jours, et l'écart. Le calcul demande de compter, sans donnée personnelle, les annonces citées par recherche : ce compteur est à ajouter à `portal_assistant_day` ou à une table voisine dans cette migration.
  - Volumes et coûts par agence, sans contenu ; le contenu ne se lit qu'en accès support, en lecture seule.
  - Écart au-delà du seuil (D-AGT-17) : une ligne dans « À traiter » de la console.
- **Écran.** `pages/plateforme/assistant-portail.component` (route `/plateforme/assistant-portail`), entrée « Assistant du portail » du groupe Plateforme dans `layout/navigation.ts` : interrupteur, plafond du jour, budget du mois, chiffres en `kpi-card`, tableau de neutralité en `ds-table`.
- **Tests.** Nouveau `PlatformPortalAssistantBackendE2ETest` : CA-AGT-053, 054. `SupportAccessBackendE2ETest` : fin de CA-AGT-055.
- **Demandes de fusion.** 6.1 Table, routes, journal, écran des réglages (1,5 à 2,5 jours). 6.2 Neutralité, volumes et coûts, ligne « À traiter » (1,5 à 2,5 jours).
- **Fini quand.** Éteindre l'assistant du portail commun rend `enabled` faux hors des domaines d'agence et laisse une ligne au journal de la plateforme ; un administrateur d'agence reçoit 403 sur la mesure de neutralité.
- **Avancement au 2027-01-02, 6.1.** Écrite. Serveur : migration `V282` (`portal_assistant_settings`, une ligne au plus, écrite au premier enregistrement ; colonnes du plan plus `changed_by_name`), `PortalAssistantCommonSettings` (tant que rien n'est enregistré : allumé, plafond de `atlas.portal-assistant.daily-cap` ; bornes : plafond de 100 à 20 000 conversations par jour, budget de 0 à 100 000 DH, 400 `PORTAL_ASSISTANT_SETTINGS` sinon et rien n'est écrit), `PlatformPortalAssistantController` (`GET` et `PUT /api/v1/admin/portal-assistant`, `SUPER_ADMIN` seul, action `PORTAL_ASSISTANT_SET` au journal de la plateforme avec un texte lisible : « Éteint », « Allumé », « Plafond : 2000 conversations par jour »), `PortalAssistantService` (portail commun éteint : `config` rend `enabled` faux, ouverture, recherche et passage de main répondent 404 hors des domaines d'agence ; les domaines d'agence ne changent pas ; le plafond du mode `ATLAS` vient de la table). Écran : `pages/plateforme/assistant-portail.component`, route `/plateforme/assistant-portail`, entrée « Assistant du portail » du groupe Plateforme ; interrupteur avec confirmation avant d'éteindre, plafond et budget, conversations ouvertes aujourd'hui, dernières lignes du journal ; bandeau quand le serveur est coupé. Tests : `PlatformPortalAssistantBackendE2ETest` (6 tests, CA-AGT-053), `assistant-portail.component.spec.ts` (13 tests), parcours 58. Écarts au plan : `atlas.portal-assistant.enabled` n'est pas remplacé, il reste le coupe-circuit du serveur (T-AGT-09, à confirmer) ; le budget du mois est gardé mais ne limite rien, faute d'IA sur le portail commun (lot 7) et de D-AGT-15 ; un budget enregistré se remplace mais ne s'efface pas ; chaque enregistrement écrit une ligne au journal, même à valeurs identiques ; les chiffres en `kpi-card` arrivent avec 6.2.
- **Avancement au 2027-01-02, 6.2.** Écrite. D-AGT-17 arrêtée le même jour pour la neutralité : 20 points sur 30 jours. Serveur : migration `V283` (`portal_assistant_advertiser_day`, une ligne par annonceur et par jour : annonces citées, visiteurs transmis, refus ; les particuliers sous `OWNERS`) ; `PortalAssistantNeutrality` (compte à chaque recherche et à chaque passage de main du portail commun, mesure sur 30 jours, parts arrondies au point, au-delà de 20 points dans les deux sens, pas de verdict sous 20 visiteurs transmis) ; `PlatformPortalAssistantVolumes` (par agence : état de l'assistant, conversations, visiteurs transmis, refus, requêtes d'IA) ; routes `GET /api/v1/admin/portal-assistant/neutrality?days` et `/volumes?days` (route ajoutée à ce plan), `SUPER_ADMIN` seul ; `PlatformTodoService` : nature `NEUTRALITY_GAP`, une ligne par annonceur au-delà du seuil, calculée à la lecture. Écran : trois sections ajoutées à `assistant-portail.component` (« 30 derniers jours », « Neutralité entre annonceurs », « Agences : volumes et coûts ») ; les chiffres en `ag-kpis` et les tables en `pf-table`, comme le reste de la console, au lieu de `kpi-card` et `ds-table` ; « À traiter » sait lire la nouvelle nature. Tests : `PlatformPortalAssistantNeutralityBackendE2ETest` (5 tests : CA-AGT-054, seuil à 20 et 21 points, volume minimal, rôles), inventaire des entités sans filtre, Vitest de la page et de l'accueil, parcours 58 étendu. Écart avec le plan : le coût se lit en requêtes d'IA, faute de tarif en dirhams (D-AGT-15) ; l'ouverture de l'accès support reste sur la fiche de l'agence, vers laquelle mène le nom de l'agence.
- **Reste après le lot 6.** Le coût en dirhams du portail commun et par agence (lot 7, D-AGT-15) ; confirmer le plancher de 20 visiteurs transmis et T-AGT-09 ; D-AGT-17 pour le prix aberrant.

### Lot 7 — IA sur le portail commun, puis sur le domaine de l'agence ; jeu d'essai (8 à 12 jours)

- **But.** Laisser un modèle répondre aux visiteurs, dans des bornes vérifiées par un jeu d'essai, d'abord au nom d'Atlas, ensuite pour les agences qui l'acceptent.
- **Exigences.** EX-AGT-022, 023, 024, 048, 049, 050, 115 ; EX-AGT-123.
- **Règles.** R-AGT-03, R-AGT-10, R-AGT-28.
- **Maquette.**
  - `#portail` avec IA : preuve d'humain avant le premier message, compteur de messages, états `annexe` (domaine d'agence sans annexe IA : l'assistant reste sans IA), `limite` (30 messages atteints), `panne` (modèle indisponible : retour à la version sans IA).
  - `#reglages`, onglet « Jeu d'essai » : résultat Réussi ou Échoué par question ; états `echec` (« L'essai a échoué sur [n] refus. L'IA de cet agent ne peut pas être allumée. ») et `annexe`.
  - `#plateforme/budget/superadmin` : budget du mois atteint, l'assistant continue sans IA.
- **Serveur.**
  - Migration : table `portal_conversation` (`org_id`, `mode`, `language`, `lines`, `expires_at`), sans coordonnée, purgée à l'échéance.
  - `POST /api/v1/portal/assistant/messages` : 403 `HUMAN_CHECK_REQUIRED`, 429 `ASSISTANT_MESSAGE_LIMIT` au 31e message, 503 `LLM_UNAVAILABLE`.
  - Le modèle ne reçoit que les champs publiés de la liste blanche ; la consigne porte les refus de R-AGT-03 ; fonction `PORTAL` dans `AiFunction` ; journal sans contenu.
  - Mode `ATLAS` : appels journalisés au nom de l'organisation de la plateforme et payés dans le budget du mois. Mode `AGENCY` : seulement si l'agence a accepté l'annexe IA, et compté dans son quota.
  - Jeu d'essai : un fichier de questions par agent IA avec la réponse attendue, dont les refus ; `POST /api/v1/agents/{key}/test-runs` ; allumer l'IA répond 409 tant qu'un refus échoue ; le même jeu tourne dans la suite de tests avec un modèle simulé.
- **Écran.** `portal-assistant.component` : en-tête « avec IA », preuve d'humain, compteur, retour à la version sans IA. `agent-settings.component` : onglet « Jeu d'essai ».
- **Tests.** `PortalAssistantBackendE2ETest` : CA-AGT-025, 026, 027. `AiSettingsBackendE2ETest` : CA-AGT-027. `AgentsBackendE2ETest` : CA-AGT-009. `PlatformPortalAssistantBackendE2ETest` : CA-AGT-056. Test du jeu d'essai : CA-AGT-064, CA-AGT-025. Parcours 52 complété avec `faux-brain-llm.ts`.
- **Demandes de fusion.** 7.1 Conversation avec IA sur le portail commun : table, route des messages, preuve d'humain, limite, purge, liste blanche, journal, budget, repli (3,5 à 5 jours). 7.2 Jeu d'essai, blocage de l'allumage, test automatique (2,5 à 3,5 jours). 7.3 Ouverture au domaine de l'agence : annexe IA, quota de l'agence, écrans (2 à 3,5 jours).
- **Fini quand.** La demande envoyée au modèle ne contient que des champs de la liste blanche ; la conversation n'existe plus après 24 heures ; un jeu d'essai où la question sur l'adresse reçoit une adresse bloque l'allumage.

### Lot 8 — Titres et descriptions par portail (5 à 8 jours)

- **But.** Proposer à l'agent un titre et une description adaptés à chaque portail, à côté de son texte.
- **Exigences.** EX-AGT-106 ; EX-AGT-123.
- **Règles.** R-AGT-01.
- **Maquette.** `#annonce`, onglet « Textes » : original et proposition côte à côte, par portail, en français et en arabe, boutons « Appliquer » et « Écarter », proposition en cuivre.
- **Serveur.** Propositions produites avec la fonction `SYNDICATION`, pour une agence qui a accepté l'annexe IA ; champs de la liste blanche, noms masqués ; quota d'IA de l'agence ; « Appliquer » appelle la route habituelle de modification de l'annonce.
- **Écran.** Onglet « Textes » de `annonce-detail.component`.
- **Tests.** `ListingAlertBackendE2ETest` et spec Vitest de l'écran : CA-AGT-052.
- **Demandes de fusion.** 8.1 Propositions par portail et leurs garde-fous (3 à 5 jours). 8.2 Onglet « Textes », appliquer et écarter, tests (2 à 3 jours).
- **Fini quand.** L'annonce ne change qu'après le clic « Appliquer ».

## 8. Travaux communs à tous les lots

| Sujet | Ce que chaque lot fait | Exigence, critère |
|---|---|---|
| Isolement entre agences | Tables d'agence avec `org_id`, colonnes de `BaseEntity`, `@Filter(orgIdFilter)` ; routes ajoutées à `TenantIsolationSweepBackendE2ETest` ; un élément illisible répond 404 | EX-AGT-121, CA-AGT-058 |
| Comptable | Refus sur chaque route nouvelle, vérifié dans `AccountantRightsBackendE2ETest` | EX-AGT-121, CA-AGT-058 |
| Suspension et lecture seule | Aucun envoi, aucun appel à un modèle ; `support/AgencyStates` dans les tests | EX-AGT-122, CA-AGT-059 |
| Modules | Routes d'agence sous `@RequiresFeature` de l'agent IA concerné | EX-AGT-120, CA-AGT-057 |
| Appels d'IA | Code de fonction de l'agent IA, journal sans contenu, liste blanche, noms masqués | EX-AGT-123, CA-AGT-025 |
| Quota d'IA | L'agent IA continue sans IA | EX-AGT-124, CA-AGT-005 |
| Design system | Composants de `design-system/index.ts`, jetons `var(--ds-*)`, racine `pro-page ds-form-stack`, `ds-page-header` ; `npm run lint:ds-colors` | EX-AGT-126 |
| Accessibilité | `sansViolationAxe` sur chaque écran final, en clair et en sombre ; contrôle à 390 px et à 1 280 px ; arabe de droite à gauche sur le portail | EX-AGT-126, CA-AGT-061 |
| Vocabulaire | « Agents IA », jamais « Agents » seul ; « agent » reste le commercial | EX-AGT-127 |
| Bases de données | Migration valable sur H2 et PostgreSQL ; dates `TIMESTAMP WITH TIME ZONE` | SF-33 § 6 |
| Contrôles du dépôt | Tests du serveur sur H2 et PostgreSQL, Vitest, Playwright sur Chromium, invariants de données, `scripts/tests/untested_routes.py --check`, `scripts/tests/routes_sans_ecran.py` et `03_technique/19_inventaire_ecrans.md`, seuils de couverture | Règles du dépôt |
| Documents | État des exigences dans SF-33, registre des changements, backlog | § 12 |

Un lot est fini quand ses critères CA-AGT passent, que ces contrôles sont verts, que les vues de la maquette citées par le lot sont reproduites à l'écran, et que SF-33 porte l'état « fait » des exigences livrées.

## 9. Traçabilité des maquettes vers le code

### Par écran

| Écran de la maquette | Route | Fichier (existant ou proposé) | États | Lots |
|---|---|---|---|---|
| `agents` | `/pro/agents-ia` | `pages/agents-ia/agents-ia.component` (nouveau) | 11 | 1, complété aux lots 3, 4, 5 par l'ouverture des cartes |
| `reglages` | `/pro/agents-ia/:key` | `pages/agents-ia/agent-settings.component` (nouveau) | 3 | 1 (réglages, essai, historique), 2 (assistant), 3, 4, 5 (réglages de chaque agent IA), 7 (jeu d'essai) |
| `relances` | `/pro/relances` | `pages/relances/relances.component` | 4 | 5 |
| `dossier` | `/pro/dossiers/:id` | `pages/dossiers/dossier-detail.component`, onglets « Suivi » et « IA » | 16 | 0 (fil), 5 (plan) |
| `annonce` | `/pro/annonces/:id` | `pages/annonces/annonce-detail.component` | 8 | 3 (alertes), 4 (estimation), 8 (textes) |
| `alertes` | `/pro/annonces` | `pages/annonces/annonces.component` | 4 | 3 |
| `portail` | accueil, recherche, fiche | `pages/portail/assistant/`, `home/`, `recherche/`, `annonce-detail/` | 8 | A0, 0, 2, 7 |
| `plateforme` | `/plateforme/assistant-portail` | `pages/plateforme/assistant-portail.component` (nouveau) | 4 | 6, 7 (budget) |
| `notifications` | cloche, WhatsApp du client | `NotificationService`, modèles WhatsApp | 1 | 2, 3, 5, 6 |

### Par état

| Écran | État | Lot | Exigences principales |
|---|---|---|---|
| `agents` | `normal`, `eteint`, `chargement`, `erreur` | 1 | EX-AGT-001, 002, 005, 006, 007 |
| `agents` | `attente` | 1 | EX-AGT-003 |
| `agents` | `forfait` | 1 | EX-AGT-003, D-AGT-09 |
| `agents` | `quota` | 1 | EX-AGT-124 |
| `agents` | `suspendue`, `lecture` | 1 | EX-AGT-122 |
| `agents` | `module1`, `module` | 1 | EX-AGT-120 |
| `reglages` | `normal` | 1, puis chaque agent IA | EX-AGT-004, 010, 020, 021, 039, 040, 074, 075, 082 |
| `reglages` | `echec`, `annexe` | 7 | EX-AGT-022, 023, 050 |
| `relances` | `normal`, `vide`, `manager`, `eteint` | 5 | EX-AGT-060, 061, 125, 009 |
| `dossier` | onglet « Fil », tous états | 0 | EX-AGT-037, 038 |
| `dossier` | `propose`, `prospection`, `eteint` | 5.1 | EX-AGT-060, 069, 072, 009 |
| `dossier` | `actif`, `manager`, `modele`, `quota`, `termine` | 5.2 | EX-AGT-061, 062, 063, 064, 073, 125 |
| `dossier` | `reponse`, `stop`, `visite`, `membre`, `etape`, `clos`, `bloque`, `retenu` | 5.3 | EX-AGT-065, 066, 067, 068, 070 |
| `annonce` | onglet « Alertes » | 3 | EX-AGT-100, 102, 103 |
| `annonce` | `normal`, `moyenne`, `faible`, `insuffisant`, `surface` | 4.1 | EX-AGT-080 à 086, 089 |
| `annonce` | `ecarte`, `sansia`, `eteint` | 4.2 | EX-AGT-087, 088, 090, 009 |
| `annonce` | onglet « Textes » | 8 | EX-AGT-106 |
| `alertes` | `normal`, `vide`, `chargement`, `eteint` | 3 | EX-AGT-101, 104, 105, 009 |
| `portail` | `normal`, `aucun`, `indisponible` | A0, 2 | EX-AGT-030 à 036, 041, 042, 044, 045, 046 |
| `portail` | `plafond` | 2 | EX-AGT-040 |
| `portail` | `eteinte` | 2 | EX-AGT-039, 122 |
| `portail` | `annexe`, `limite`, `panne` | 7 | EX-AGT-048, 049, 050 |
| `plateforme` | `normal`, `eteint` | 6 | EX-AGT-110, 112 |
| `plateforme` | `ecart` | 6 | EX-AGT-111 |
| `plateforme` | `budget` | 6, 7 | EX-AGT-110, 115 |
| `notifications` | `normal` | 2, 3, 5, 6 | SF-33 § 10 |

### Par rôle

| Rôle de la maquette | Rôle technique | Ce que le code doit garantir | Vérifié par |
|---|---|---|---|
| `admin` | `ADMIN` | Lit et règle tout dans son agence | `AgentsBackendE2ETest` |
| `manager` | `MANAGER` | Lit l'écran, lance l'aperçu, valide les plans ; n'allume rien | CA-AGT-003 |
| `agent` | `AGENT` | Ses dossiers, ses annonces ; pas d'écran Agents IA | CA-AGT-003, 029, 051 |
| `agent2` | `AGENT`, collègue | 404 sur le plan ou l'alerte d'un autre quand « mes dossiers » s'applique | CA-AGT-029, 051 |
| `comptable` | `ACCOUNTANT` | Refus partout | CA-AGT-058 |
| `support` | `SUPER_ADMIN` en accès support | Lecture seule, 60 minutes, motif écrit ; toute écriture répond 403 | CA-AGT-055 |
| `superadmin` | `SUPER_ADMIN` | Pilote le portail commun ; volumes et coûts seulement ; n'allume jamais l'agent IA d'une agence | CA-AGT-053, 054, 055 |
| `moderateur` | `MODERATOR` | Reçoit les signalements venus de la conversation | CA-AGT-023 |
| `owner` | `OWNER` | Visiteurs transmis sur ses annonces ; repère de prix seul ; au lot 4.3, la fourchette des propositions reçues, sans comparables ni avis de valeur | CA-AGT-047, 068 |
| `visiteur` | aucun compte | Converse, demande à être recontacté, arrête par « stop » | Parcours 50, CA-AGT-035 |
| `client` | aucun compte | Reçoit les étapes du plan ; pas d'assistant dans son espace | Parcours 52 |

## 10. Reprise de la maquette dans le dépôt

- La maquette est entrée au lot 0 dans `frontend/design-system-source/`, à côté de `meeting.html`, `meeting.css` et `meeting.js` : `agents-ia.html`, `agents-ia.css` et ses scripts dans `agents-ia/`. Elle a une entrée dans `index.html` et dans le menu de `shell.js`.
- Elle n'a pas de `tokens.css` à elle : la page pointe sur celui du dépôt.
- La maquette sert de référence visuelle et de liste de contrôle. Son code n'est pas réutilisé dans Angular : les écrans réels emploient les composants `ds-*` du dépôt, que les classes de la maquette imitent.
- Les textes de la maquette sont repris tels quels. Ceux que SF-33 ne donnait pas (accord qui nomme l'annonceur, mentions de la version avec IA) passent par l'avocat avant le lot 2 ou le lot 7. Les chaînes arabes nouvelles passent par le relecteur avant la demande de fusion 2.3.
- Les données de démonstration de la maquette (Détroit Immobilier, Tanger) servent de modèle aux jeux de données des parcours Playwright.

## 11. Risques

| N° | Risque | Probabilité | Effet | Parade | Lot |
|---|---|---|---|---|---|
| 1 | Meta refuse ou tarde à approuver les modèles | Moyenne | Fort : le lot 5 n'envoie rien hors de la fenêtre de 24 heures | Dépôt avant le lot 0 ; canal suivant ou étape sautée (EX-AGT-064) ; lot 6 avancé | 5 |
| 2 | La CNDP ou l'avocat tardent | Moyenne | Fort : le lot 7 ne part pas | Dépôt avant le lot 0 ; lot 8 avancé ; chaque agent IA marche déjà sans IA | 7 |
| 3 | L'avocat change le texte d'accord après le lot 2 | Moyenne | Faible | La preuve garde la version du texte (EX-AGT-042) | 2 |
| 4 | Trop peu d'annonces comparables dans la plupart des quartiers | Moyenne | Moyen : beaucoup d'estimations sans chiffre | Mesurer la part sans chiffre sur les données réelles dès la demande de fusion 4.1 ; élargissement à la ville | 4 |
| 5 | Une donnée d'un autre annonceur sort par les comparables ou par le PDF | Faible | Fort | Masquage dans l'objet de réponse, CA-AGT-043, balayage d'isolement | 4 |
| 6 | Le modèle donne une adresse, une remise ou un conseil | Moyenne | Fort | Jeu d'essai bloquant (EX-AGT-023), liste blanche, retour à la version sans IA | 7 |
| 7 | La limite de WhatsApp par personne retient les messages | Moyenne | Moyen | Report de 24 heures, deux reports au plus (EX-AGT-067) | 5 |
| 8 | La mesure de neutralité est instable sur de petits volumes | Forte | Faible | Fenêtre de 30 jours, seuil de 20 points (D-AGT-17), pas d'alerte sous 20 visiteurs transmis sur la période (fixé à la demande 6.2, à confirmer) | 6 |
| 9 | Deux chantiers prennent le même numéro de migration | Moyenne | Faible | Numéro pris à la fusion (T-AGT-05) | Tous |
| 10 | La fiche du dossier, déjà volumineuse, régresse | Moyenne | Moyen | Plan de suivi dans un composant à part ; parcours existants rejoués | 5 |
| 11 | Les charges sont sous-estimées | Moyenne | Moyen | Reprise de l'estimation au découpage de chaque lot ; le lot 8 est le premier à reporter | Tous |
| 12 | Une agence voit une carte d'agent IA qui ne fait encore rien | Faible | Faible | Clé de module ouverte à la livraison (T-AGT-04) | 1 à 5 |

## 12. Documents à mettre à jour

| Quand | Document | Quoi |
|---|---|---|
| Lot 0 (fait) | `docs/atlas-immobilier/02_fonctionnel/specs/SF-33_agents_ia.md` | Ajout, avec les six corrections du § 3 |
| Lot 0 (fait) | `specs/README.md` | Ligne SF-33 |
| Lot 0 (fait) | `02_regles_metier.md` | R-AGT-01 à 28 |
| Lot 0 (fait) | `00_nomenclature_codes.md` | Codes du § 6 de SF-33, § 11 quinquies |
| Lot 0 (fait) | `05_roadmap/02_backlog_mvp_execution.md`, `01_roadmap_jalons.md`, `03_registre_changements.md` | Ligne 31, entrée « Après le lancement », CH-022 |
| Chaque lot | SF-33, § 1 et tableaux d'exigences | État « fait », date, demande de fusion |
| Chaque lot | `05_roadmap/03_registre_changements.md` | Ce qui a changé |
| Chaque lot avec route | `03_technique/19_inventaire_ecrans.md` | Routes et écrans |
| Lots 1, 5, 7 | `03_technique/20_assistant_atlas_ia.md` | Lien avec l'écran Agents IA, remplacement du brouillon de relance |
| Lots 1, 6 | `03_technique/10_rbac_permissions.md` | Droits du § 7 de SF-33 |
| Lots 2, 3, 5, 6 | `03_technique/09_notifications.md` | Notifications du § 10 de SF-33 |
| Lots 1 à 8 | Pages d'aide de la vitrine | Une page par agent IA livré |

## 13. Hypothèses

- « SD » dans la demande désigne la spécification SF-33.
- Une seule personne développe, à plein temps sur ce chantier ; les semaines du § 1 ne comptent ni jour férié, ni attente d'un tiers, ni travail sur un autre chantier.
- Les charges des lots sont celles de SF-33 ; leur répartition entre demandes de fusion est une proposition de ce plan.
- Les constats du § 3 viennent d'une lecture du dépôt au commit `94cafa2`, par recherche de noms de classes et de fichiers. L'absence de bibliothèque PDF côté serveur et de preuve d'humain est le résultat de cette recherche, pas d'une revue complète des dépendances.
- Les noms de paquets, de classes et de composants nouveaux sont des propositions.
- Aucun délai de réponse de Meta, de la CNDP ou de l'avocat n'est supposé : le plan dit seulement quel lot attend quoi.
- Les décisions ouvertes sont prises dans le sens des propositions de SF-33 ; une décision contraire change les vues de maquette citées au § 5.
