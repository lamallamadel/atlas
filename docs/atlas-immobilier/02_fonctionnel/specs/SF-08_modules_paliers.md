# SF-08 Modules et paliers : ce que chaque agence peut utiliser, et à quel prix

> **Type** : AS-IS  
> **Statut** : En revue (grille par utilisateur du 2026-12-29, PR en brouillon ; la section quotas WhatsApp ci-dessous décrit l'ancienne grille par agence)  
> **Source de vérité** : Oui (clés de modules, état par défaut, paliers commerciaux)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `7a93ba0`  
> **Dépendances** :  
- `docs/atlas-immobilier/03_architecture/08_securite_multi_agence.md`  
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md`  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-02_vitrine_b2b.md` (page Tarifs)

Ancien nom : `05_feature_flags_plans.md`, renommé le 2026-12-14.

## Objectif
Permettre une **plateforme unique** avec des **modules activables** par organisation (`org_id`), sans dupliquer les produits.

Le backend reste la **source de vérité** :
- l’UI masque/affiche (confort)
- l’API **enforce** (403/limit) selon l’entitlement

## Convention de clés (stable)
- `core.*` : capacités socle
- `module.*` : modules activables
- `addon.*` : add-ons monétisables
- `exp.*` : expérimentations

## Catalogue

Le catalogue réel est l'énumération `entitlement/Feature` (24 clés). Les clés suivantes, écrites ici en 2026, **n'existent pas dans le code** et restent des idées : `module.trust.kyc`, `module.location`, `module.financement`, `module.invest`, `module.quartier`, `module.gestion_locative`, `module.conciergerie`, `addon.boost`, `addon.verified`. Le code a en plus `addon.esign` (signature électronique, SF-07) et `addon.public_api` (API publique, SF-12).

### Core (socle)
- `core.identity` : Auth, users, RBAC
- `core.annonce` : Annonces CRUD + publication + médias
- `core.search` : recherche + carte
- `core.dossier` : Dossiers/CRM basique (pipeline, assignation)
- `core.rdv` : RDV/visites
- `core.timeline` : messages + événements
- `core.audit` : audit immuable
- `core.consent` : consentements

### Modules
- `module.trust.basic` : déduplication + modération (MVP)
- `module.trust.kyc` : badges + KYC léger (V1)
- `module.neuf` : promoteurs / programmes / lots (V1)
- `module.location` : dossier locataire (V1)
- `module.financement` : pré‑qualification & routage partenaires (V1)
- `module.invest` : rendement & scénarios (V1.5)
- `module.quartier` : data quartier, scores (V1.5)
- `module.gestion_locative` : incidents, quittances, prestataires (V1.5)
- `module.conciergerie` : services courte durée (V1.5)
- `module.coop_habitat` : groupement/cotisations/allocation/projet (V2 — conformité)
- `module.mandate_marketplace` : bourse aux mandats, propositions aux propriétaires (TO-BE, cas d'usage n°1) ; réservé aux agences vérifiées ; quota `quota.mandate_proposals_month` selon le plan
- `module.lead_auto_ack` : accusé de réception automatique d'un contact du portail (livré, phase « parité ») ; WhatsApp si l'agence a configuré son numéro et fait approuver le modèle Meta `lead_acknowledgement` (corps : {{1}} prénom, {{2}} bien, {{3}} agence), sinon e-mail ; jamais pour une annonce de particulier ; actif par défaut
- `module.closing` : onglet *Compromis et documents* (livré, phase 3 « transactions réussies ») : conditions suspensives avec tâches et rappels au client, projet de compromis marocain en dirhams ; actif par défaut, bloqué côté API quand il est désactivé
- `module.visit_booking` : visites réservées en ligne depuis la fiche annonce du portail (livré, phase 4 « transactions réussies ») : créneaux libres des agents, confirmation WhatsApp ou e-mail, lien d'annulation ; réglage dans *Équipe*, fermé par défaut ; actif par défaut, bloqué côté API quand il est désactivé
- `module.conversion_score` : chances de conclure sur la fiche dossier (livré, phase 5 « transactions réussies ») : modèle commun activé seulement s'il passe la barrière de qualité, en observation par défaut, mesure face à l'issue réelle dans *Gagnés / perdus* ; actif par défaut, bloqué côté API quand il est désactivé
- `module.next_actions` : suggestions d'action sur les dossiers (livré, phase 2 « transactions réussies ») : en observation par défaut, affichées sur décision de l'administrateur ou d'un manager ; actif par défaut, bloqué côté API quand il est désactivé
- `module.win_loss` : page *Gagnés / perdus* de l'espace Pro (livré, phase 1 « transactions réussies ») : taux de gain par source, délai du premier contact et écart au repère de prix, temps par étape, raisons ; administrateurs et managers ; actif par défaut, bloqué côté API quand il est désactivé
- `module.journey` : page *Parcours* de l'espace Pro (livré, phase 6 « transactions réussies ») : dossiers arrivés suivis étape par étape, comparés à la période précédente, par source et par agent ; administrateurs et managers ; actif par défaut, bloqué côté API quand il est désactivé

### Add-ons
- `addon.boost` : mise en avant / ranking
- `addon.verified` : vérification renforcée annonce
- `addon.export` : exports (audit/dossiers)
- `addon.reporting_plus` : reporting avancé
- `addon.integrations` : connecteurs (WhatsApp Business API, webhooks, partenaires)

## Paliers commerciaux (AS-IS)

**Décision du 2026-12-29** : un prix **par utilisateur et par mois**, quelle que soit la taille de l'agence, en **quatre niveaux**. Tous les utilisateurs d'une agence sont au même niveau. L'assistant IA est dans tous les niveaux, avec un modèle plus capable à partir de Premium. Montants hors taxes ; source : `billing/Plan.java` (prix), `billing/PlanLimits.java` (quotas), `billing/PlanFeatures.java` (modules par niveau) ; affichés à l'identique sur `/biz/tarifs` et dans Paramètres → Abonnement. Grille complète : document « Nouvelle grille de prix » du 2026-12-29.

| Niveau | Prix mensuel HT par utilisateur | En annuel, par mois |
|---|---|---|
| Essentiel | 119 MAD | 95 MAD |
| Agence | 189 MAD | 151 MAD |
| Premium | 249 MAD | 199 MAD |
| Réseau | 299 MAD | 239 MAD |

- Le prix est multiplié par le nombre d'utilisateurs choisi (`agency_subscription.seats`, 1 à 999). Sans nombre envoyé, Atlas prend les membres actifs de l'agence.
- Abonnement annuel : remise de 20 %. TVA : 20 %.
- Essai : 14 jours (`atlas.billing.trial-days`). Pendant l'essai, toutes les fonctions sont ouvertes (comme le promet la vitrine), avec les quotas du niveau Agence pour 3 utilisateurs.
- Paiement par carte (Stripe) ou par virement sur facture.
- **Migration** (`V265__Per_user_pricing.sql`) : colonne `seats`, sans conversion des anciens paliers, puisque l'offre n'était pas encore en ligne et qu'aucune agence n'était abonnée (Adel, 2026-12-30).

### Quotas par utilisateur et par mois

| | Essentiel | Agence | Premium | Réseau |
|---|---|---|---|---|
| Messages WhatsApp inclus | 50 | 100 | 150 | 200 |
| Demandes à l'IA | 100 | 500 | 1 500 (dont 100 avancées) | 3 000 (dont 150 avancées) |
| Stockage | 2 Go | 5 Go | 10 Go | 20 Go |
| Mandats signés | 5 | 15 | 40 | 80 |
| Dossiers actifs | 1 000 | 5 000 | 15 000 | 20 000 |
| Annonces publiées | 50 | 200 | illimitées | illimitées |
| Propositions bourse aux mandats | 3 | 10 | 25 | 50 |
| Campagnes | 2 | 20 | illimitées | illimitées |
| Rapports | 2 | 10 | 50 | 100 |
| API (requêtes par minute, clés) | non incluse | 60, 2 clés | 600, 10 clés | 600, 25 clés |
| Comptes e-mail branchés | 1 | 2 | 3 | 5 |

**Appliqués par le code** : messages (`MessageQuotaService`, quota × utilisateurs), demandes à l'IA de l'assistant (`AssistantSettings`), part avancée (`llm/AiTier`, compte `ai_call_log.tier`), débit de l'API (`ApiKeyLimits` ; Essentiel garde 60 par minute pour les flux Mubawab et Avito), campagnes en cours ou à venir (`CampaignService` : la création, ou la réouverture d'une campagne terminée, est refusée par un 409 `CAMPAIGN_LIMIT` ; les campagnes terminées ne comptent pas). **Écrits mais pas encore appliqués** : stockage, mandats signés, dossiers, annonces par niveau, propositions, rapports, nombre de clés d'API, comptes e-mail.

### Modules par niveau

`PlanFeatures` donne le niveau minimal d'un module. Hors niveau, l'API répond 403 `PLAN_UPGRADE_REQUIRED` avec la clé et le niveau à prendre.

| À partir de | Modules |
|---|---|
| Agence | `module.visit_booking`, `module.closing`, `module.win_loss`, `module.next_actions`, `module.conversion_score`, `addon.public_api`, `addon.mcp`, `module.agent.follow_up`, `module.agent.valuation` (SF-33, proposition de D-AGT-09 à confirmer ; hors niveau, la carte de l'agent IA est Bloquée et l'allumage répond 409 `AGENT_BLOCKED`) |
| Premium | `module.journey`, `module.neuf` |
| Réseau | `module.meeting` |

Fonctions de la grille sans clé de module, donc **pas encore réservées à un niveau** : espace client, logo et couleurs, domaine propre, appels avec le numéro de l'agence, multi-agences, audit, applications privées, connecteurs HubSpot et autres.

### Assistant IA par niveau

Le backend envoie au cerveau l'en-tête `X-LLM-Tier` : `FAST` (modèle par défaut) pour Essentiel et Agence ; `ADVANCED` (Claude Sonnet, `anthropic_advanced_model`) pour l'assistant et les clauses en Premium et Réseau, tant que la part avancée du mois n'est pas épuisée ; `ADVANCED_DEEP` (même modèle, effort `high`) en Réseau. Le choix d'un modèle par l'agence ou le super-admin passe avant. La lecture des photos par l'IA demande le niveau Agence.

### Prix fondateur (décidé le 2026-12-14)

- **Règle** : −50 % (`Plan.FOUNDER_DISCOUNT_PERCENT`) sur les 12 premiers mois payés (`Plan.FOUNDER_MONTHS`), pour les **20 premières agences** (`Plan.FOUNDER_MAX_AGENCIES`, décision du 2026-12-29) qui choisissent leur offre pendant que l'offre est ouverte. Le compteur `founder_offer` (V265) est pris sous verrou au premier choix. La remise s'ajoute à celle de l'abonnement annuel.
- **Ouverture** : `atlas.billing.founder-offer.enabled` (variable `ATLAS_BILLING_FOUNDER_OFFER_ENABLED`, `true` par défaut). La fermer n'enlève rien aux agences qui en ont déjà le droit.
- **Droit** : au premier choix d'offre, `agency_subscription.founder_until` = début de la première période payée (fin de l'essai) + 12 mois. Une agence qui a déjà une offre ou un prix fondateur n'en reçoit pas d'autre.
- **Facturation** : une période qui commence avant `founder_until` porte une ligne « Prix fondateur −50 % (12 premiers mois) » négative sur le hors taxes ; la TVA suit (`Pricing.quote(…, founder)`). Par carte, le prix Stripe reste le prix public et un coupon Stripe de 50 % couvre les prélèvements mensuels restants, ou la première année.
- **Affichage** : page Tarifs de la vitrine (bandeau, prix barré, FAQ) et Paramètres → Abonnement (mention et ligne de remise dans le total). La vitrine garde un interrupteur `founderOffer` à passer à `false` quand l'offre ferme.
- **Migration** : `V196__Founder_price.sql` (colonne `founder_until`).

### Messages WhatsApp et SMS inclus (décidé et validé le 2026-12-14)

> Depuis le 2026-12-29, le quota se compte **par utilisateur** (tableau « Quotas par utilisateur et par mois » ci-dessus) ; le tableau par palier qui suit est l'ancienne grille, gardé pour ses hypothèses de coût. Les règles de comptage, de packs et de blocage n'ont pas changé.

**Décisions produit (2026-12-14)** : les messages envoyés aux clients et aux propriétaires sont inclus dans l'abonnement jusqu'à un quota mensuel, et deux façons d'envoyer coexistent (« Garder les deux ») :

1. **Compte de l'agence** : elle branche ses propres comptes Meta et Twilio, comme aujourd'hui ; Meta et Twilio la facturent directement, **hors quota**.
2. **Compte Atlas** : l'agence sans compte envoie par celui d'Atlas ; ses messages sont **inclus jusqu'au quota** de son palier.

**Quotas validés par le produit le 2026-12-14** (« Oui »). Ils ne s'appliquent qu'au compte Atlas.

| Palier | Messages payants inclus par mois | Soit par utilisateur inclus | Coût estimé pour Atlas | Part du prix HT |
|---|---|---|---|---|
| Essentiel | 300 | 100 | ≈ 74 MAD (116 au pire) | ≈ 11 % (17 % au pire) |
| Agence | 800 | 80 | ≈ 198 MAD (308 au pire) | ≈ 15 % (24 % au pire) |
| Réseau | 2 000 | 67 | ≈ 496 MAD (770 au pire) | ≈ 20 % (31 % au pire) |

- **Ce qui compte dans le quota** : les messages WhatsApp à modèle que Meta facture (utilitaire : accusé de réception, confirmation et rappel de visite, invitation à l'espace client, alerte ; marketing : pitch hors fenêtre de 24 h). Un SMS compte pour 10 messages, car il coûte environ dix fois plus.
- **Hors quota** : les réponses de l'agent dans la fenêtre de 24 h (Meta en offre 1 000 par numéro et par mois, au-delà au tarif utilitaire) ; les codes de signature du propriétaire, envoyés et payés par la plateforme.
- **Au-delà du quota** : pack de 500 messages à 250 MAD HT (0,50 MAD le message), ou blocage des envois à modèle jusqu'au mois suivant si l'agence n'achète pas de pack. Les réponses dans la fenêtre de 24 h ne sont jamais bloquées.
- **Hypothèses de coût** : tarifs Meta pour le Maroc au 2026-10-01 (marketing 0,0414 USD, utilitaire et authentification 0,0230 USD par message délivré), SMS Twilio vers le Maroc 0,2244 USD ; 1 USD ≈ 9,3 MAD (à ajuster) ; mélange 80 % utilitaire, 20 % marketing ; « au pire » = 100 % marketing. Usage estimé : environ 75 messages payants par agent actif et par mois (30 accusés de réception, 30 confirmations et rappels de visite, 10 pitchs hors fenêtre, 5 invitations).
- **Livré (compteur)** : table `message_quota_usage` (une ligne par agence et par mois, migration V197) et colonne `billing_mode` (`AGENCY` par défaut, ou `ATLAS`) sur `whatsapp_provider_config` et `sms_provider_config`. En mode `ATLAS`, un message à modèle réussi compte 1, un SMS 10 ; une réponse libre dans la fenêtre de 24 h n'est pas comptée. Au-delà du quota et des packs du mois, l'envoi échoue avec `MESSAGE_QUOTA_EXCEEDED` sans appeler Meta ni Twilio. L'agence reçoit une alerte à 80 % puis à 100 %. Elle voit son compteur dans Paramètres → Abonnement (`GET /api/v1/message-quota`). L'équipe Atlas pose le mode (`PUT /api/v1/admin/message-quota/{orgId}/mode`) et ajoute des packs (`POST /api/v1/admin/message-quota/{orgId}/packs`). Le paiement du pack n'est pas branché : ce point d'appel est l'endroit où le brancher.
- **Écart avec le code (avant le compteur)** : le compte de l'agence existe déjà (`whatsapp_provider_config`, `sms_provider_config` par organisation). Le compte Atlas pour une agence reste à construire : choix du compte à l'installation, envoi par les comptes d'Atlas (Atlas fournisseur technique Meta avec sa ligne de crédit, ou numéro partagé ; sous-comptes Twilio d'Atlas), et compteur mensuel par agence et par catégorie. Le compteur existant (`whatsapp_rate_limit`) limite le débit sur 24 h, il ne compte pas le mois. Voir SF-09, EX-MSG-012 et EX-MSG-014.

### Visibilité des modules au lancement (décision du 2026-12-14)

| Module | Au lancement |
|---|---|
| Marque blanche (SF-13) | Visible |
| Assistants IA (SF-10) | Visibles |
| Coop habitat (SF-11), `module.coop_habitat` | Masqué, coupé par défaut |
| API publique (SF-12), `addon.public_api` | Masquée, coupée par défaut |
| Agents IA (SF-33), `module.agent.portal`, `module.agent.follow_up`, `module.agent.valuation`, `module.agent.syndication` | `module.agent.portal` et `module.agent.follow_up` : masqués, coupés par défaut. `module.agent.syndication` (lot 3) et `module.agent.valuation` (lot 4.3) : ouverts par défaut. Ouvert, chaque agent IA reste éteint tant que l'administrateur de l'agence ne l'allume pas |
| Application mobile | Masquée : workflows de build lancés à la main seulement |

L'ancien découpage en plans (`plan.free`, `plan.pro_starter`, `plan.pro_growth`, `plan.promoteur`, `plan.enterprise`) et la table `org_feature` avec limites n'ont jamais été construits ; ils sont retirés de cette spec.

## Notes d’implémentation (contrat)
- Un check unique : `Entitlements.check(orgId, featureKey)`
- Annotation/middleware : `@RequiresFeature("module.trust.basic")`
- Quotas : `QuotaService.assertWithinLimit(orgId, "limits.dossiers.monthly_max")`

## Implémentation (étape 7, décidée le 2026-11-24)

- **Catalogue :** `entitlement/Feature`, qui reprend les clés ci-dessus plus `addon.esign` (signature électronique) et `addon.public_api` (API publique : lecture des dossiers par clé d'API et webhooks sortants, ajouté le 2026-12-14).
- **Stockage :** table `feature_flag` (`org_id`, `feature_key`, `enabled`), sans nouvelle migration.
  - Sans ligne, un module est **actif**, sauf ceux que liste `atlas.features.off-by-default` (variable `ATLAS_FEATURES_OFF_BY_DEFAULT`).
  - **Coupés par défaut au lancement (décision du 2026-12-14) :** `module.coop_habitat` et `addon.public_api`. Depuis le 2026-12-31, les quatre clés `module.agent.*` de SF-33 le sont aussi ; un serveur qui définit la variable doit les y ajouter, car elle remplace la liste. Le super-admin les active agence par agence. Marque blanche et IA restent actives.
  - **Module gardé (depuis le 2027-01-01, SF-03 R-CRM-26) :** `module.dossier_finance` reste fermé sans ligne `feature_flag`, même absent de cette liste, tant que sa clé n'est pas écrite dans `atlas.features.guarded-open` (variable `ATLAS_FEATURES_GUARDED_OPEN`, vide par défaut). Oublier la clé dans `ATLAS_FEATURES_OFF_BY_DEFAULT` n'ouvre donc plus ces données à toutes les agences.
  - Les tests d'intégration tournent avec la liste vide (tous les modules actifs, et le module gardé ouvert par `guarded-open` dans les profils de test) ; `EntitlementDefaultsTest` garde l'état par défaut de la production.
  - Le socle `core.*` est toujours actif et ne peut pas être désactivé.
- **Contrôle :** `EntitlementService.require(feature)`, appelé par `@RequiresFeature` sur un contrôleur ou une méthode.
  - Un module désactivé répond 403 `FEATURE_DISABLED` avec sa clé.
  - `@SkipFeatureCheck` exempte un rappel de prestataire, comme le webhook DocuSign.
  - L'état est gardé en mémoire 30 secondes par instance.
- **Modules bloqués aujourd'hui :**
  - `module.coop_habitat` : les 5 contrôleurs Coop ;
  - `module.neuf` : programmes, lots, réservations de lots ;
  - `addon.export` : export des leads ;
  - `addon.esign` : signature électronique, sauf le webhook ;
  - `addon.public_api` : `/api/public/v1/dossiers`, `/api/public/v1/webhooks/test` et la gestion des webhooks (`/api/v1/developer/webhooks`). Les clés d'API et les flux Mubawab et Avito (`/api/public/v1/syndication/*`) n'en dépendent pas.

  L'export RGPD (`/data-export`) n'est jamais bloqué.
- **Gestion :** super-admin seulement, via `PUT /api/v1/admin/white-label/{orgId}/features/{key}?enabled=`, qui crée la ligne au besoin. `GET /api/v1/features` donne à l'écran l'état des modules de l'agence ; le bouton « Exporter » est masqué sans `addon.export`, le menu Coop sans `module.coop_habitat`, et la partie dossiers et webhooks de *Paramètres → Accès API* sans `addon.public_api`.
- **Pas encore :**
  - plans → modules (les plans du provisioning restent `starter` / `professional` / `enterprise`, avec leurs anciennes clés `whatsapp_integration`… non appliquées) ;
  - quotas (`maxDossiers` reste informatif ; seul le quota d'annonces est appliqué) ;
  - `module.trust.basic`, `addon.reporting_plus` et `addon.integrations` sont au catalogue mais non bloqués ;
  - le JSON `features` de la configuration white label n'est pas lu.
