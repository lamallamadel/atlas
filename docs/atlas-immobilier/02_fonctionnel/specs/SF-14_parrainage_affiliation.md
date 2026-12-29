# SF-14 Parrainage et affiliation : des agences et des partenaires qui recommandent Atlas, récompensés quand l'agence recommandée paie

> **Type** : TO-BE, construit  
> **Statut** : Validé (décisions d'Adel du 2026-12-28). Le module est construit sur `master` (package `referral/`, migration V199 à passer à la main) mais éteint par défaut (`ATLAS_REFERRAL_ENABLED=false`, `environment.referral`). Sur 21 exigences, 20 sont faites et 1 manquante (l'espace partenaire, phase 2). Adel a validé les douze décisions de la section 14 et le seuil de versement le 2026-12-28 : les valeurs chiffrées de cette spec (durées, plafonds, seuils) sont décidées. Restent ouverts Q-PAR-02 et Q-PAR-03.  
> **Source de vérité** : Oui (règles du programme de parrainage client et du programme partenaires, écrans, données)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-28, sur la branche `feat/sf14-parrainage-lancement` partie de `master` au commit `ec085c2` (lecture du code et tests, sans lancer l'application)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (paliers, prix publics, prix fondateur)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-02_vitrine_b2b.md` (pages `/biz`, formulaire de démo)  
- `docs/atlas-immobilier/02_fonctionnel/08_workflow_b2b_demo.md` (pipeline démo interne, statuts `B2B_*`)  
- `docs/atlas-immobilier/04_qa_prod/05_securite_conformite.md` (loi 09-08, déclaration CNDP)

## 1. En bref

Atlas se vend par le bouche-à-oreille entre agences et par les personnes qui conseillent les agences (consultants, comptables, formateurs, réseaux). Ce module donne à chacun un lien et un code personnels, enregistre qui a recommandé quelle agence, et récompense le recommandant **seulement quand l'agence recommandée est devenue cliente payante**. Deux programmes, séparés :

- **Parrainage client** : une agence cliente recommande une autre agence. Récompense : un mois d'abonnement offert, en avoir sur sa facture (D-PAR-02). Pas d'argent versé.
- **Programme partenaires** (affiliation) : une entreprise ou un auto-entrepreneur recommande des agences. Récompense : une prime unique, versée par virement contre facture (D-PAR-04).

Livraison par phases (section 3, D-PAR-11) : le parrainage client au lancement, qui n'a plus de date ; les partenaires gérés à la main au début, leur espace en ligne ensuite.

```mermaid
flowchart LR
  P[Parrain ou partenaire] -->|partage son lien ou son code| V[Vitrine /biz ou formulaire de démo]
  V --> D[Demande de démo]
  D -->|attribution enregistrée| A[Attribution EN_ATTENTE]
  A --> O[Agence créée, essai]
  O -->|2 mois payés| Q[Attribution QUALIFIEE]
  Q --> R1[Avoir : 1 mois offert au parrain]
  Q --> R2[Prime partenaire, versée chaque trimestre]
```

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Administrateur d'une agence cliente (parrain) | `ADMIN` | Récupère son lien et son code, partage, suit ses filleuls et ses mois offerts |
| Manager d'une agence cliente | `MANAGER` | Voit la page de parrainage en lecture seule |
| Agence recommandée (filleule) | aucun, puis `ADMIN` après création | Arrive par le lien ou saisit le code ; obtient un essai plus long |
| Partenaire (apporteur d'affaires) | aucun en phase 1 ; rôle `PARTNER` proposé en phase 2 | Postule, signe un contrat, recommande, facture ses primes |
| Équipe Atlas | `SUPER_ADMIN` | Valide les partenaires et les attributions, déclare un parrain à la main, prépare les versements |
| Commercial Atlas | `SUPER_ADMIN` (aujourd'hui) | Déclare le parrain indiqué par le prospect pendant la démo |

## 3. Périmètre

**Inclus :**

- Phase 0 (avant le lancement) : décisions, conditions du programme et contrat d'apporteur d'affaires relus par un avocat, finalité ajoutée à la déclaration CNDP, pages vitrine prêtes derrière un drapeau désactivé. Condition pour passer à la phase 1 : société marocaine créée et déclaration CNDP déposée.
- Phase 1 (lancement, sans date à ce jour) : parrainage client complet (lien, code, attribution, avoir automatique après validation manuelle) ; partenaires suivis par l'équipe dans le back-office, primes calculées par l'application, versements faits à la main.
- Phase 2 (mois 4 à 6 après le lancement) : espace partenaire en ligne, validation automatique des attributions sans signal de fraude, export des versements. Condition proposée : environ 20 agences payantes ou 10 parrainages qualifiés.
- Phase 3 (après 9 mois) : à rediscuter avec les chiffres (paliers de prime, programme réseau).

**Exclu :**

- Commission récurrente sur la durée de l'abonnement (prime unique, décision D-PAR-04).
- Particuliers sans statut comme partenaires (décision D-PAR-08).
- Envoi d'e-mails ou de messages d'invitation par Atlas à une adresse saisie par un parrain : le parrain partage lui-même (règle R-PAR-12).
- Le parrainage de clients finaux d'une agence (acquéreurs, propriétaires) : c'est la source de dossier `DossierSource.REFERRAL` du CRM de l'agence, sans lien avec ce module.
- Les conditions financières propres à un réseau partenaire, négociées au cas par cas hors de cette spec.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-PAR-001 | Chaque agence cliente doit disposer d'un code de parrainage unique et d'un lien `/biz?ref=CODE`, visibles par son administrateur. | Fait (`ReferralController` `/api/v1/referral/me`, `/me/code`, `pages/settings/referral-settings.component.ts`) |
| EX-PAR-002 | Le code d'un lien `?ref=` doit être retenu 90 jours sur les pages `/biz` du même navigateur et joint à la demande de démo. | Fait (`pages/vitrine/shared/vitrine-referral.ts` : code gardé 90 jours, `atlas.referral.link-days`) |
| EX-PAR-003 | Le formulaire de démo doit accepter un code saisi à la main et dire tout de suite s'il est reconnu. | Fait (`referralCodeCheck` de `pages/vitrine/shared/vitrine-referral.ts`, à la sortie du champ sur `/biz/demo` et sur le bloc « On vous a donné un code ? » de `/biz/parrainage`, qui ouvre `/biz/demo?code=…`) |
| EX-PAR-004 | Une demande de démo portant un code valide doit créer une attribution en attente rattachée au parrain ou au partenaire. | Fait (`ReferralAttributionService.onDemoLead`, événement `ReferralLeadSubmitted` de `PublicLeadService`) |
| EX-PAR-005 | L'équipe Atlas doit pouvoir déclarer un parrain à la main sur une demande de démo, avec une preuve obligatoire. | Fait (`POST /api/v1/admin/referral/attributions`, preuve obligatoire, `ReferralAdminService`) |
| EX-PAR-006 | Une attribution doit être refusée automatiquement pour une agence déjà cliente ou ancienne cliente, une demande déjà au stade démo planifiée avant le premier clic, ou une agence qui partage ICE, RC, téléphone ou domaine d'e-mail avec le parrain. | Fait (`ReferralAttributionService` : signaux `MEME_ICE`, RC, téléphone, domaine, agence cliente, `DEMO_SCHEDULED_OR_LATER`) |
| EX-PAR-007 | À la création de l'agence filleule, l'attribution doit être liée à son organisation et l'essai doit durer 30 jours au lieu de 14. | Fait (`ReferralAttributionService.link`, essai porté à `referee-trial-days` = 30) |
| EX-PAR-008 | Une attribution doit passer à « Qualifiée » quand l'agence filleule a payé deux mois, ou une année puis 60 jours sans remboursement ; pour un virement, à la date où la facture est marquée payée. | Fait (`ReferralAttributionService.onInvoicePaid` et `dailyRun`, `annual-qualify-days` = 60) |
| EX-PAR-009 | En phase 1, une attribution qualifiée doit être validée par l'équipe Atlas avant de créer la récompense. | Fait (`POST /api/v1/admin/referral/attributions/{id}/validate`) |
| EX-PAR-010 | Une récompense de parrainage client doit s'appliquer comme une ligne négative « Mois offert, parrainage de <agence> » sur la prochaine facture du parrain, dans la limite de 12 mois offerts par période de 12 mois. | Fait (`ReferralCreditService` : mois offert sur la facture suivante, plafond `credit-cap` = 12) |
| EX-PAR-011 | Une récompense partenaire doit valoir un mois du palier choisi par l'agence filleule, au prix public, et être versée chaque trimestre dès que le total acquis atteint le seuil de versement. | Fait (`ReferralAdminService` : un mois du palier de la filleule ; versement trimestriel au-delà de `payout-threshold-cents`) |
| EX-PAR-012 | Une récompense doit être reprise si l'agence filleule est remboursée, impayée ou frauduleuse dans les 90 jours qui suivent la qualification. | Fait : l'impayé est repris tout seul par la tâche quotidienne (`ReferralAdminService.reclaimUnpaid`, section 5.1) ; le remboursement et la fraude sont repris à la main par l'équipe (`POST /api/v1/admin/referral/rewards/{id}/reclaim`), car la facturation d'Atlas n'enregistre pas de remboursement (D-PAR-12) |
| EX-PAR-013 | Une agence filleule ne doit ouvrir droit qu'à une seule récompense, au premier parrain enregistré, et jamais en plus d'une prime commerciale interne. | Fait (`ReferralAttributionService.link` : `ALREADY_REFERRED`, premier parrain retenu) |
| EX-PAR-014 | L'administrateur parrain doit voir la liste de ses filleuls avec leur état, sans aucune donnée de facturation de l'agence filleule. | Fait (`ReferralService.Referee` : nom seulement une fois l'agence créée, aucune donnée de facturation) |
| EX-PAR-015 | Un partenaire doit pouvoir postuler depuis `/biz/partenaires` avec une case de consentement non cochée par défaut. | Fait (`POST /api/v1/portal/referral/partner-applications`, `pages/vitrine/partenaires/partenaires.component.ts`) |
| EX-PAR-016 | L'équipe Atlas doit pouvoir accepter, suspendre ou clore un partenaire, et un code de partenaire suspendu ne doit plus créer d'attribution. | Fait (`PATCH /api/v1/admin/referral/partners/{id}` ; `usableCode` ignore un recommandant qui n'est pas actif) |
| EX-PAR-017 | L'équipe Atlas doit pouvoir préparer un versement trimestriel par partenaire et le marquer payé avec la référence de sa facture. | Fait (`POST /api/v1/admin/referral/payouts`, `/payouts/{id}/paid`, export) |
| EX-PAR-018 | Les pages `/biz/parrainage` et `/biz/partenaires` doivent exister en français et en arabe et rester masquées tant que le drapeau du module est désactivé. | Fait (routes `/biz/parrainage` et `/biz/partenaires` sous `referralPagesOn`, textes dans `i18n/vitrine-messages.ar.ts`) |
| EX-PAR-019 | Les e-mails du module ne doivent partir que vers des comptes existants (parrain, partenaire ayant postulé, administrateur de l'agence filleule). | Fait (`ReferralService.ReferralMail` : e-mail de la plateforme, jamais vers une adresse saisie par le parrain) |
| EX-PAR-020 | Une réclamation d'attribution doit être acceptée dans les 30 jours qui suivent la création de l'agence filleule. | Fait (`ReferralAdminService` : `CLAIM_TOO_LATE` au-delà de `claim-days` = 30) |
| EX-PAR-021 | L'espace partenaire (phase 2) doit montrer au partenaire ses attributions, primes et versements, sans données de facturation des agences. | Manquant (phase 2 : aucune route `/partenaire`) |

### UC-PAR1 — Une agence cliente parraine une autre agence

- **Déclencheur :** l'administrateur ouvre Paramètres → Parrainage.
- **Préconditions :** module activé (`atlas.referral.enabled=true`) ; abonnement de l'agence au statut actif ou en essai.
- **Scénario nominal :**
  1. L'administrateur copie son lien ou ouvre le message WhatsApp prérempli, et l'envoie lui-même à une agence qu'il connaît.
  2. L'agence filleule ouvre `/biz?ref=CODE` ; le code est retenu 90 jours.
  3. Elle demande une démo ; la demande `CRM_LEAD_B2B_DEMO` porte le code ; une attribution `EN_ATTENTE` est créée.
  4. Après la démo, l'équipe crée l'agence ; l'attribution est liée à l'organisation ; l'essai dure 30 jours ; le prix fondateur s'applique s'il est encore ouvert.
  5. L'agence filleule paie son deuxième mois ; l'attribution passe à `QUALIFIEE`.
  6. L'équipe valide ; une récompense `AVOIR` `ACQUISE` est créée ; la prochaine facture du parrain porte la ligne « Mois offert ».
- **Variantes et erreurs :**
  - Code inconnu sur le lien : rien n'est retenu, la page s'affiche normalement.
  - Code inconnu saisi sur le formulaire : « Ce code n'existe pas. Vérifiez-le auprès de la personne qui vous l'a donné. » La demande part quand même, sans code.
  - Agence déjà cliente : l'attribution est créée `REJETEE` avec le motif « Déjà cliente » ; le parrain voit « Non retenue ».
  - Plafond de 12 mois offerts atteint : la récompense reste `ACQUISE` mais n'est appliquée qu'au mois où le plafond le permet ; le parrain voit « En attente du plafond ».
- **Exigences :** EX-PAR-001 à 010, 012 à 014, 019.

### UC-PAR2 — Un partenaire postule puis recommande

- **Déclencheur :** une personne remplit le formulaire de `/biz/partenaires`.
- **Préconditions :** pages vitrine du module publiées.
- **Scénario nominal :**
  1. Le formulaire crée une candidature `CANDIDAT` ; un e-mail de réception part à l'adresse saisie, que la personne vient de donner elle-même avec son consentement.
  2. L'équipe Atlas vérifie le statut (société ou auto-entrepreneur, ICE), envoie le contrat hors application, puis passe le partenaire à `ACTIF` ; un code de partenaire est créé.
  3. Le partenaire recommande ; les attributions suivent UC-PAR1 étapes 2 à 5.
  4. À la validation, une récompense `PRIME` `ACQUISE` est créée, du montant d'un mois du palier de l'agence filleule au prix public.
  5. Chaque trimestre, si le total acquis atteint le seuil, l'équipe prépare un versement ; le partenaire envoie sa facture ; l'équipe paie par virement et marque le versement `VERSE` avec la référence.
- **Variantes et erreurs :**
  - Particulier sans statut : candidature refusée avec le motif « Statut non accepté ».
  - Partenaire suspendu : son lien ne retient plus de code ; les attributions déjà qualifiées restent dues sauf fraude.
- **Exigences :** EX-PAR-004, 011 à 013, 015 à 017, 019.

### UC-PAR3 — Le commercial déclare un parrain pendant la démo

- **Déclencheur :** le prospect dit en démo qu'il vient de la part de quelqu'un.
- **Scénario nominal :** dans le back-office, l'équipe ouvre la demande de démo, choisit le parrain ou le partenaire, joint la preuve (capture d'un message, nom du contact) ; l'attribution est créée `EN_ATTENTE` avec la source `DECLARATION`.
- **Variantes et erreurs :** une attribution existe déjà pour cette demande : « Cette demande a déjà un parrain : <nom>. Le premier parrain enregistré est retenu. »
- **Exigences :** EX-PAR-005, 013.

### UC-PAR4 — Réclamation d'un parrain

- **Déclencheur :** un parrain écrit à l'équipe qu'une agence recommandée n'apparaît pas dans sa liste.
- **Scénario nominal :** dans les 30 jours qui suivent la création de l'agence filleule, l'équipe peut créer l'attribution avec la source `RECLAMATION` et une preuve ; au-delà, elle la refuse.
- **Exigences :** EX-PAR-020.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-PAR-01 | Le premier parrain enregistré pour une agence est retenu ; un clic ou un code plus récent ne le remplace pas. | `ReferralAttributionService` |
| R-PAR-02 | Le code d'un lien est retenu 90 jours, côté navigateur, sur les pages `/biz` ; il n'est lu qu'à l'envoi d'une demande. | `vitrine.service.ts`, `POST /api/v1/portal/leads` |
| R-PAR-03 | Exclusions automatiques : agence déjà cliente ou ancienne cliente ; demande déjà au statut `B2B_SCHEDULED` ou au-delà avant la date du premier clic ; même ICE, même RC, même téléphone ou même domaine d'e-mail (hors domaines de messagerie grand public) que le parrain. | `ReferralAttributionService` |
| R-PAR-04 | Qualification : deux mensualités payées, ou un paiement annuel suivi de 60 jours sans remboursement. Un mois offert à l'agence filleule ne compte pas comme payé. | `SubscriptionService.onInvoicePaid`, `markPaid` |
| R-PAR-05 | Phase 1 : toute attribution qualifiée attend une validation de l'équipe avant de créer la récompense. | Back-office |
| R-PAR-06 | Avoir client : un mois du palier du parrain, au prix qu'il paie à ce moment (prix fondateur compris), hors utilisateurs supplémentaires ; 12 au plus par période glissante de 12 mois ; jamais convertible en argent. | `Pricing.quote` |
| R-PAR-07 | Prime partenaire : un mois du palier choisi par l'agence filleule au prix public HT, au moment de la qualification. | `ReferralRewardService` |
| R-PAR-08 | Versement partenaire : trimestriel, par virement, dès que le total acquis atteint le seuil de versement ; contre facture du partenaire ; TVA selon le statut du partenaire. | Back-office, `referral_payout` |
| R-PAR-09 | Reprise : remboursement, impayé ou fraude dans les 90 jours suivant la qualification. Une prime déjà versée est déduite du versement suivant. Un mois offert déjà déduit d'une facture n'est plus repris. | `ReferralAdminService.reclaim` (à la main), `reclaimUnpaid` (impayé, chaque jour) |
| R-PAR-10 | Une seule récompense par agence filleule ; jamais en plus d'une prime commerciale interne sur la même agence. | `ReferralRewardService` |
| R-PAR-11 | Agence filleule : essai de 30 jours au lieu de `atlas.billing.trial-days` ; garde le prix fondateur s'il est encore ouvert à sa création. | `TenantProvisioningService` |
| R-PAR-12 | Atlas n'envoie aucun message à une adresse ou un numéro saisi par un parrain ; le parrain partage lui-même. | Conception (aucun champ « inviter par e-mail ») |
| R-PAR-13 | Interdits pour les partenaires, au contrat : prospection par e-mail ou WhatsApp sans consentement, achat du mot-clé « Atlas Immobilier » en publicité, faux comptes. Une infraction suspend le partenaire. | Contrat, back-office |
| R-PAR-14 | Réclamation acceptée pendant 30 jours après la création de l'agence filleule. | Back-office |
| R-PAR-15 | Partenaires acceptés : sociétés et auto-entrepreneurs, avec un ICE de 15 chiffres, exigé à la candidature et à la saisie par l'équipe. | `ReferralService.partnerIce` |

### 5.1 Reprise automatique sur impayé (EX-PAR-012)

La tâche quotidienne du parrainage (`ReferralScheduler`, `atlas.referral.cron`) appelle `ReferralAdminService.reclaimUnpaid` après le rattachement et la qualification. Elle regarde chaque attribution `QUALIFIEE` dont la qualification date de moins de `clawback-days` jours (90).

- **Impayé** : l'abonnement de l'agence filleule est actif (`ACTIVE`) et son accès est passé en lecture seule, c'est-à-dire que la période payée est finie et que le délai de grâce (`atlas.billing.grace-days`, 7 jours) est passé sans paiement. Une résiliation (`CANCELLED`) n'est pas un impayé.
- **Avant la validation** de l'équipe : l'attribution passe à `ANNULEE`, motif « Impayé de l'agence recommandée » ; il n'y a plus rien à valider.
- **Après la validation** : la récompense passe à `REPRISE` avec le même motif et l'attribution à `ANNULEE`. Une prime d'un versement préparé en sort (le versement disparaît s'il passe sous le seuil) ; une prime déjà versée est déduite du versement suivant.
- **Mois offert déjà déduit d'une facture** : il est gardé, comme pour une reprise à la main (`CREDIT_ALREADY_APPLIED`), parce que la facture ne serait pas corrigée.
- **Prévenu** : à chaque reprise, à la main ou automatique, l'administrateur parrain reçoit une alerte (in-app et e-mail) et un partenaire un e-mail « Votre récompense de parrainage a été annulée », avec l'agence, le motif et ce qui change (section 9.9).
- Le parrain voit la ligne « Non retenue ». La tâche rejouée ne reprend rien deux fois.

### Cycle de vie d'une attribution

```mermaid
stateDiagram-v2
  [*] --> EN_ATTENTE: lien, code, déclaration ou réclamation
  [*] --> REJETEE: exclusion automatique (R-PAR-03)
  EN_ATTENTE --> QUALIFIEE: 2 mois payés (R-PAR-04)
  EN_ATTENTE --> REJETEE: refus de l'équipe
  EN_ATTENTE --> ANNULEE: agence non créée après 180 jours
  QUALIFIEE --> QUALIFIEE: validation (crée la récompense)
  QUALIFIEE --> ANNULEE: remboursement, impayé ou fraude sous 90 jours
```

### Cycle de vie d'une récompense

```mermaid
stateDiagram-v2
  [*] --> ACQUISE: attribution validée
  ACQUISE --> VERSEE: avoir appliqué sur une facture, ou prime payée
  ACQUISE --> REPRISE: R-PAR-09
  VERSEE --> REPRISE: R-PAR-09 (déduite du versement suivant)
```

## 6. Modèle de données

Migration `V199__Referral_program.sql`, dans les deux jeux de migrations (PostgreSQL et H2), à passer à la main sur le serveur (ADR 0007).

| Table | Champs principaux | Rôle |
|---|---|---|
| `referral_partner` | id, type (`CLIENT` \| `PARTENAIRE`), org_id (pour un client), raison sociale, statut juridique, ICE, contact (nom, e-mail, téléphone), statut (`CANDIDAT`, `ACTIF`, `SUSPENDU`, `CLOS`), date du contrat, consentement (texte, date) | Qui recommande |
| `referral_code` | id, partner_id, code (unique, 6 à 8 caractères sans ambiguïté), actif, créé le | Code et lien |
| `referral_attribution` | id, code_id, demande de démo (`case_id`), org_id filleule, source (`LIEN`, `CODE`, `DECLARATION`, `RECLAMATION`), date du premier clic, statut (`EN_ATTENTE`, `QUALIFIEE`, `REJETEE`, `ANNULEE`), motif, preuve, validée par, validée le | Lien entre un recommandant et une agence |
| `referral_reward` | id, attribution_id, type (`AVOIR` \| `PRIME`), montant HT en centimes, palier, statut (`EN_ATTENTE`, `ACQUISE`, `VERSEE`, `REPRISE`), facture où l'avoir s'applique, payout_id | Ce qui est dû |
| `referral_payout` | id, partner_id, trimestre, total HT, TVA, référence de la facture du partenaire, statut (`PREPARE`, `VERSE`), payé le | Versements partenaires |
| `referral_program_rule` | clé, valeur, depuis le | Valeurs réglables : durée du lien, essai filleul, plafond d'avoirs, seuil de versement, délais de reprise et de réclamation |

Contraintes : une seule attribution non rejetée par demande de démo et par organisation filleule ; un code unique sur toute la plateforme ; toutes les tables sont hors du périmètre d'une agence (`SUPER_ADMIN`), sauf la lecture filtrée par `org_id` du parrain pour la page Parrainage.

Ajouts à l'existant : `AgencySubscriptionEntity` garde la date de fin d'essai calculée avec R-PAR-11 ; la ligne « Mois offert » passe par `Pricing.quote` et, pour un paiement par carte, par un coupon Stripe d'un mois.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | OWNER | SUPER_ADMIN | Visiteur |
|---|---|---|---|---|---|---|
| Voir son lien, son code et ses filleuls | Oui | Lecture | Non | Non | Oui | Non |
| Régénérer son code | Oui | Non | Non | Non | Oui | Non |
| Saisir un code sur le formulaire de démo | — | — | — | — | — | Oui |
| Postuler comme partenaire | — | — | — | — | — | Oui |
| Valider ou rejeter une attribution, déclarer un parrain | Non | Non | Non | Non | Oui | Non |
| Gérer les partenaires et les versements | Non | Non | Non | Non | Oui | Non |
| Voir son espace partenaire (phase 2) | rôle `PARTNER` proposé | | | | Oui | Non |

## 8. API

Phase 1 en place (backend). Tout répond 404 tant que `atlas.referral.enabled` vaut `false` (valeur par défaut).

| Méthode | Route | Rôle | Réponses |
|---|---|---|---|
| GET | `/api/v1/referral/me` | ADMIN, MANAGER | 200 code, lien, compteurs, filleuls ; 404 si le module est désactivé |
| POST | `/api/v1/referral/me/code` | ADMIN | 200 nouveau code (l'ancien reste valable 30 jours) |
| PUT | `/api/v1/referral/me/visibility` | ADMIN | 200, afficher ou non le nom de l'agence à ses filleuls |
| GET | `/api/v1/referral/subscription-info` | ADMIN, MANAGER | 200 mois offerts en attente, essai prolongé, nom du parrain s'il l'accepte |
| GET | `/api/v1/portal/referral/codes/{code}` | public | 200 `{ valide: true, type }` sans nom du parrain ; 404 ; limité en débit |
| POST | `/api/v1/portal/leads` | public | champs `referralCode`, `referralFromLink`, `referralClickedAt` facultatifs ; code inconnu ignoré sans erreur |
| POST | `/api/v1/portal/referral/partner-applications` | public | 201 ; 400 si consentement absent ; limité en débit |
| GET | `/api/v1/admin/referral/attributions?statut=` | SUPER_ADMIN | 200 liste (non paginée en phase 1) |
| GET | `/api/v1/admin/referral/demo-requests?q=` | SUPER_ADMIN | 200 demandes de démo, pour une déclaration |
| POST | `/api/v1/admin/referral/attributions` | SUPER_ADMIN | 201 déclaration ou réclamation, preuve obligatoire ; 409 si un parrain existe déjà ou réclamation hors délai |
| POST | `/api/v1/admin/referral/attributions/{id}/agency` | SUPER_ADMIN | 200 rattachement à l'agence créée |
| POST | `/api/v1/admin/referral/attributions/{id}/validate` | SUPER_ADMIN | 200 ; 409 si non qualifiée ou déjà validée |
| POST | `/api/v1/admin/referral/attributions/{id}/reject` | SUPER_ADMIN | 200, motif obligatoire |
| GET, POST | `/api/v1/admin/referral/partners` | SUPER_ADMIN | liste, saisie d'un candidat |
| PATCH | `/api/v1/admin/referral/partners/{id}` | SUPER_ADMIN | accepter (date du contrat), refuser, suspendre (motif), réactiver, clore |
| GET | `/api/v1/admin/referral/rewards` | SUPER_ADMIN | 200 |
| POST | `/api/v1/admin/referral/rewards/{id}/reclaim` | SUPER_ADMIN | 200 reprise, motif obligatoire, dans les 90 jours |
| GET, POST | `/api/v1/admin/referral/payouts` | SUPER_ADMIN | liste ; préparation des versements d'un trimestre (`2027-T1`), aucun virement fait |
| POST | `/api/v1/admin/referral/payouts/{id}/paid` | SUPER_ADMIN | 200, référence de facture et date obligatoires |
| GET | `/api/v1/admin/referral/payouts/export?trimestre=` | SUPER_ADMIN | 200 CSV (point-virgule) |
| GET | `/api/v1/admin/referral/rules` | SUPER_ADMIN | 200 règles en vigueur (lues dans la configuration) |
| GET | `/api/v1/partner/me` | PARTNER (phase 2) | non fait |

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/parrainage` | Parrainer une agence | Lien, code, message à partager, filleuls, mois offerts |
| `/pro/parametres/abonnement` | Abonnement (existant) | Bandeau des mois offerts, ligne « Mois offert » sur la facture |
| `/pro/parrainage` | Parrainage et partenaires (back-office) | Onglets Attributions, Partenaires, Récompenses, Versements, Règles |
| `/pro/parrainage/partenaires/:id` | Fiche partenaire (back-office) | Identité, contrat, codes, attributions, primes, versements |
| `/biz/parrainage` | Page publique du parrainage client | Explique le programme aux clients et aux agences filleules |
| `/biz/partenaires` | Page publique du programme partenaires | Explique le programme, formulaire de candidature |
| `/biz/demo` | Demander une démo (existant) | Champ « Code de parrainage » ajouté |
| `/partenaire` | Espace partenaire (phase 2) | Suivi des recommandations, primes et versements |

Le détail de chaque écran suit. Les textes sont donnés en français ; les pages `/biz` passent aussi en arabe par le même mécanisme de traduction que le reste de la vitrine, avec les termes de `01_cadrage/06_glossaire_arabe.md`.

### 9.1 Paramètres → Parrainage (`/pro/parametres/parrainage`)

- **Accès :** onglet « Parrainage » (icône cadeau) dans la section Agence des paramètres, après « Abonnement ». ADMIN en écriture, MANAGER en lecture, masqué pour AGENT et quand le module est désactivé.
- **But :** donner à l'administrateur de quoi recommander Atlas en dix secondes, et lui montrer ce que ça lui a rapporté.

| Bloc | Contenu | Actions |
|---|---|---|
| En-tête | Titre « Parrainez une agence ». Sous-titre : « Pour chaque agence qui devient cliente grâce à vous, vous recevez un mois d'abonnement offert. L'agence que vous recommandez profite de 30 jours d'essai au lieu de 14. » Lien « Voir les conditions » vers `/biz/parrainage#conditions`. | — |
| Votre lien | Champ en lecture seule `https://<domaine>/biz?ref=CODE` | « Copier le lien » ; message « Lien copié » pendant 3 secondes |
| Votre code | Code en gros caractères, avec la phrase « À donner si l'agence demande la démo par téléphone ou sur le formulaire. » | « Copier le code » ; « Changer de code » (ADMIN), avec confirmation « L'ancien code restera valable 30 jours. » |
| Partager | Bouton « Envoyer par WhatsApp » qui ouvre WhatsApp avec un message prérempli que l'administrateur choisit d'envoyer : « Bonjour, j'utilise Atlas Immobilier pour gérer mon agence. Avec ce lien, vous avez 30 jours d'essai : <lien> ». Pas de champ pour saisir une adresse ou un numéro. | Ouvre `wa.me` sans destinataire |
| Vos résultats | Trois chiffres : « Agences recommandées », « Devenues clientes », « Mois offerts gagnés ». Une ligne : « Mois offerts restants à appliquer : N ». | — |
| Vos filleuls | Tableau : nom de l'agence filleule, date de la demande, état affiché (« Demande reçue », « En essai », « Cliente, en cours de vérification », « Mois offert gagné », « Mois offert appliqué le <date> », « Non retenue »). Aucune donnée de facturation de la filleule. | Tri par date |

- **États :**
  - Chargement : squelettes des blocs.
  - Aucun filleul : « Vous n'avez encore recommandé aucune agence. Partagez votre lien à une agence que vous connaissez. »
  - Abonnement suspendu ou résilié : le lien et le code restent visibles, avec « Votre abonnement n'est pas actif : les mois offerts seront appliqués à sa reprise. »
  - Erreur de chargement : « Impossible d'afficher votre parrainage pour le moment. Réessayez dans quelques minutes. » avec « Réessayer ».
  - Plafond atteint : bandeau « Vous avez atteint 12 mois offerts sur les 12 derniers mois. Les suivants seront appliqués au fil des mois. »
- **Règles :** R-PAR-06, R-PAR-10, R-PAR-12. Le nom d'une agence filleule n'est montré qu'une fois l'agence créée ; avant, la ligne affiche « Agence en cours de démo ».

### 9.2 Paramètres → Abonnement (existant, `/pro/parametres/abonnement`)

- **Ajouts :**
  - Bandeau quand l'agence a des mois offerts en attente : « Vous avez N mois offerts grâce au parrainage. Le prochain s'appliquera sur votre facture du <date>. » Lien « Voir mon parrainage ».
  - Sur l'aperçu de la prochaine facture et sur les factures : ligne négative « Mois offert, parrainage de <agence filleule> », montant HT égal au mois du palier, TVA recalculée sur le total.
  - Pour une agence filleule en essai : « Essai de 30 jours grâce au parrainage de <agence ou partenaire>. Fin le <date>. » Le nom du parrain n'apparaît que si le parrain a accepté d'être nommé (case dans 9.1, cochée par défaut pour un client, à valider en D-PAR-07).
- **Règles :** R-PAR-06, R-PAR-11.

### 9.3 Back-office Parrainage et partenaires (`/plateforme/parrainages`)

Dans le code, le back-office est dans la console plateforme (`pages/plateforme/plateforme.routes.ts`, `pages/referral/referral-admin.component.ts`), et non sous `/pro`.


- **Accès :** SUPER_ADMIN uniquement, entrée de menu « Parrainage » à côté de « Abonnements » et « Usage des agences ».
- **Onglet Attributions** (ouvert par défaut sur « À valider ») :

| Colonne | Contenu |
|---|---|
| Agence filleule | Nom, ou nom de la demande de démo si l'agence n'est pas créée |
| Recommandée par | Nom du parrain ou du partenaire, type |
| Source | Lien, Code, Déclaration, Réclamation |
| Premier clic | Date |
| Paiements | « 0/2 », « 1/2 », « 2/2 », ou « Annuel payé le <date> » |
| Signaux | Alertes : même ICE, même téléphone, même domaine, demande déjà en démo avant le clic, remboursement |
| Statut | En attente, Qualifiée, Rejetée, Annulée |

  - Filtres : statut, type de recommandant, période. Recherche par nom.
  - Actions par ligne : « Valider » (seulement si Qualifiée et sans signal bloquant), « Rejeter » (motif obligatoire, liste : Déjà cliente, Même entreprise, Démo antérieure, Fraude, Autre avec texte), « Voir la demande de démo ».
  - Action en tête : « Déclarer un parrain » : choix de la demande de démo, du recommandant, source Déclaration ou Réclamation, preuve obligatoire (texte ou pièce jointe). Erreurs : « Cette demande a déjà un parrain : <nom>. Le premier parrain enregistré est retenu. » ; « Réclamation hors délai : l'agence a été créée il y a plus de 30 jours. »
  - Vide : « Aucune attribution à valider. »
- **Onglet Partenaires :** tableau (raison sociale, statut juridique, ICE, statut, date du contrat, agences recommandées, devenues clientes, primes acquises). Actions : « Accepter » (demande la date du contrat ; crée le code), « Suspendre » (motif), « Clore ». Filtre « Candidatures » pour les nouvelles demandes. Vide : « Aucun partenaire pour le moment. »
- **Onglet Récompenses :** tableau (recommandant, agence filleule, type Avoir ou Prime, montant HT, statut, facture ou versement lié). Action « Reprendre » avec motif (R-PAR-09).
- **Onglet Versements :** choix du trimestre ; bouton « Préparer les versements » qui crée un versement par partenaire au-dessus du seuil ; tableau (partenaire, total HT, TVA, total TTC, statut) ; actions « Marquer payé » (référence de la facture du partenaire et date obligatoires) et « Exporter en CSV ». Message si rien à verser : « Aucun partenaire n'atteint le seuil ce trimestre. »
- **Onglet Règles :** valeurs de `referral_program_rule` en lecture, avec la date depuis laquelle chacune vaut. Modification réservée au déploiement en phase 1.

### 9.4 Fiche partenaire (`/pro/parrainage/partenaires/:id`)

- Identité : raison sociale, statut juridique, ICE, contact, adresse de facturation, coordonnées bancaires (saisies par l'équipe, affichées masquées sauf les 4 derniers chiffres).
- Contrat : date de signature, version des conditions, fichier joint.
- Codes : liste, avec « Désactiver » et « Créer un code ».
- Historique : attributions, récompenses, versements, journal des changements de statut avec auteur et date.

### 9.5 Page publique `/biz/parrainage`

- **Accès :** visiteurs ; masquée (404) tant que le drapeau du module est désactivé ; lien depuis le pied de page commun et depuis la page Tarifs.
- **Contenu :**
  1. Titre : « Recommandez Atlas Immobilier à une agence, recevez un mois offert. »
  2. Trois étapes : « Partagez votre lien depuis Paramètres → Parrainage », « L'agence demande une démo et profite de 30 jours d'essai », « Quand elle a payé deux mois, vous recevez un mois offert ».
  3. Bloc pour l'agence recommandée : « On vous a donné un code ? » avec un champ et le bouton « Demander ma démo », qui ouvre `/biz/demo` avec le code prérempli.
  4. Questions fréquentes : délai, plafond, cumul avec le prix fondateur, que se passe-t-il si l'agence était déjà en contact avec nous.
  5. Ancre `#conditions` : conditions du programme (texte validé par l'avocat en phase 0, annexé aux CGV).
- **États :** code saisi inconnu : « Ce code n'existe pas. Vérifiez-le auprès de la personne qui vous l'a donné. » ; code reconnu : « Code reconnu : vous aurez 30 jours d'essai. » Le bouton ouvre `/biz/demo?code=CODE` même si le code est inconnu. Si le serveur ne répond pas, aucun message.

### 9.6 Page publique `/biz/partenaires`

- **Accès :** visiteurs ; masquée tant que le drapeau est désactivé.
- **Contenu :** à qui s'adresse le programme (consultants, comptables, formateurs, réseaux d'agences), ce que le partenaire reçoit (une prime par agence devenue cliente, versée chaque trimestre contre facture), ce qui est interdit (R-PAR-13), formulaire de candidature.

| Champ du formulaire | Règle |
|---|---|
| Raison sociale | Obligatoire |
| Statut juridique | Obligatoire : Société, Auto-entrepreneur. Pas d'option « Particulier » |
| ICE | Obligatoire, 15 chiffres |
| Nom et prénom du contact | Obligatoire |
| E-mail professionnel | Obligatoire, format vérifié |
| Téléphone | Obligatoire, format marocain ou international |
| Ville | Facultatif |
| Comment comptez-vous recommander Atlas ? | Facultatif, 500 caractères |
| Consentement | Case non cochée : « J'accepte qu'Atlas Immobilier utilise ces informations pour étudier ma candidature et me recontacter à ce sujet. » Obligatoire |

- **États :** envoi réussi : « Merci. Nous étudions votre candidature et revenons vers vous sous 5 jours ouvrés. » ; consentement non coché : « Cochez la case pour que nous puissions étudier votre candidature. » ; erreur serveur : « L'envoi n'a pas abouti. Réessayez ou écrivez-nous depuis la page Contact. »

### 9.7 Formulaire de démo (existant, `/biz/demo`)

- **Ajout :** champ facultatif « Code de parrainage », prérempli par le code de `/biz/demo?code=…` (bloc de `/biz/parrainage`), sinon par le code retenu par un lien. Vérification à la sortie du champ par `GET /api/v1/portal/referral/codes/{code}` : coche verte « Code reconnu : vous aurez 30 jours d'essai. » ou le message d'erreur de 9.5. Le nom du parrain n'est jamais affiché.
- **Règles :** R-PAR-01, R-PAR-02. Le texte de consentement existant ne change pas.

### 9.8 Espace partenaire (phase 2, `/partenaire`)

- **Accès :** compte avec le rôle `PARTNER` proposé, créé par l'équipe à l'acceptation ; aucune donnée d'agence cliente hors du nom des agences recommandées.
- **Contenu :** lien et code ; tableau des agences recommandées avec l'état (mêmes libellés que 9.1) ; primes acquises, en attente, reprises ; versements avec trimestre, montant et statut ; documents (contrat, conditions) ; bouton « Déposer ma facture » quand un versement est préparé.
- **États :** vide : « Aucune agence recommandée pour l'instant. Partagez votre lien. »

### 9.9 E-mails

Tous partent d'Atlas, vers un compte existant ; aucun n'est envoyé à une adresse saisie par un parrain.

| Événement | Destinataire | Objet | Contenu |
|---|---|---|---|
| Agence filleule devenue cliente et validée | Administrateur parrain | « Un mois offert grâce à votre recommandation » | Nom de l'agence filleule, date d'application de l'avoir, lien vers Paramètres → Parrainage |
| Avoir appliqué | Administrateur parrain | Pas d'e-mail séparé : la ligne figure sur la facture | — |
| Récompense reprise | Administrateur parrain ou partenaire | « Votre récompense de parrainage a été annulée » | Agence concernée, motif en clair, ce qui change sur la prochaine facture ou le prochain versement |
| Candidature reçue | Contact de la candidature | « Nous avons bien reçu votre candidature » | Délai de réponse, rappel de ce qui a été saisi, sans lien de connexion |
| Candidature acceptée | Contact du partenaire | « Bienvenue dans le programme partenaires Atlas Immobilier » | Code, lien, conditions, contact de l'équipe |
| Candidature refusée | Contact de la candidature | « Votre candidature au programme partenaires » | Refus poli, motif général |
| Versement préparé | Contact du partenaire | « Votre prime du <trimestre> est prête » | Montant HT, mentions à porter sur la facture, adresse de facturation d'Atlas |
| Versement payé | Contact du partenaire | « Votre prime du <trimestre> a été versée » | Montant, date, référence |
| Essai prolongé | Administrateur de l'agence filleule | Ajout d'une phrase à l'e-mail de bienvenue existant | « Vous profitez de 30 jours d'essai grâce au parrainage. » |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Mois offert gagné | Administrateur parrain | E-mail, in-app (badge sur l'onglet Parrainage) | Non (compte client, information sur son abonnement) |
| Récompense reprise | Parrain ou partenaire | E-mail | Non (relation contractuelle) |
| Candidature partenaire | Contact de la candidature | E-mail | Oui, case du formulaire |
| Versement préparé ou payé | Partenaire | E-mail | Non (relation contractuelle) |
| Nouvelle attribution à valider | Équipe Atlas | In-app back-office | — |

## 11. Conformité et sécurité

- Données personnelles traitées : contact du partenaire, ICE, coordonnées bancaires, lien entre deux agences. Finalité « programme de parrainage et d'affiliation » à ajouter à la déclaration CNDP avant la phase 1.
- Prospection : Atlas n'écrit à personne sur la foi d'un parrain (R-PAR-12) ; les partenaires s'engagent au contrat à ne prospecter qu'avec consentement (R-PAR-13).
- Code retenu par le navigateur : à mentionner dans la politique de cookies ; besoin d'un bandeau à confirmer avec l'avocat en phase 0.
- Conditions du programme annexées aux CGV ; contrat d'apporteur d'affaires pour chaque partenaire ; textes relus par un avocat en phase 0.
- Facturation des primes et traitement fiscal selon le statut du partenaire : à confirmer avec le comptable en phase 0 ; les versements partent de la société marocaine.
- Isolation : un parrain ne voit que ses filleuls, sans leurs factures ; la vérification publique d'un code ne révèle pas le nom du parrain ; limitation de débit sur la vérification de code et sur la candidature.
- Coordonnées bancaires : chiffrées au repos, visibles masquées, journal des consultations.
- Fraude : signaux de R-PAR-03 affichés au back-office ; validation manuelle en phase 1.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-PAR-001 | EX-PAR-002 | Étant donné un visiteur arrivé par `/biz?ref=ABC123`, quand il envoie une demande de démo 10 jours plus tard depuis `/biz/demo`, alors la demande porte le code `ABC123`. | Sans test |
| CA-PAR-002 | EX-PAR-003 | Étant donné un code inconnu saisi, quand le champ perd le focus, alors le message « Ce code n'existe pas… » s'affiche et la demande peut partir sans code. | `referral.spec.ts` (« Vitrine → code tapé ») |
| CA-PAR-003 | EX-PAR-006 | Étant donné une agence avec le même ICE que le parrain, quand l'attribution est créée, alors elle est `REJETEE` avec le motif « Même entreprise ». | Sans test |
| CA-PAR-004 | EX-PAR-007 | Étant donné une attribution en attente, quand l'agence filleule est créée, alors sa fin d'essai est à 30 jours. | Sans test |
| CA-PAR-005 | EX-PAR-008 | Étant donné une filleule mensuelle, quand sa deuxième facture est payée, alors l'attribution passe à `QUALIFIEE`. | Sans test |
| CA-PAR-006 | EX-PAR-010 | Étant donné un parrain avec une récompense acquise, quand sa facture suivante est calculée, alors elle porte une ligne négative égale à un mois de son palier, TVA recalculée. | Sans test |
| CA-PAR-007 | EX-PAR-010 | Étant donné un parrain avec 12 mois offerts appliqués sur les 12 derniers mois, quand une 13e récompense est acquise, alors elle n'est pas appliquée avant que le plafond le permette. | Sans test |
| CA-PAR-008 | EX-PAR-012 | Étant donné une filleule impayée (lecture seule) 40 jours après la qualification, alors la récompense passe à `REPRISE` et le parrain est prévenu ; une filleule résiliée, ou impayée plus de 90 jours après la qualification, garde la récompense. Le remboursement est repris à la main. | `ReferralBackendE2ETest` (`aMonthOffIsTakenBackWhenTheReferredAgencyStopsPaying`, `anUnpaidReferralNotYetValidatedIsCancelledButAResignationIsNot`) |
| CA-PAR-009 | EX-PAR-013 | Étant donné une demande déjà rattachée à un parrain, quand l'équipe déclare un autre parrain, alors l'API répond 409. | Sans test |
| CA-PAR-010 | EX-PAR-014 | Étant donné un MANAGER du parrain, quand il ouvre la page Parrainage, alors il voit les filleuls sans bouton « Changer de code » ni donnée de facturation. | Sans test |
| CA-PAR-011 | EX-PAR-018 | Étant donné le drapeau du module désactivé, quand un visiteur ouvre `/biz/parrainage`, alors la page n'existe pas. | Sans test |
| CA-PAR-012 | EX-PAR-019 | Il n'existe aucun champ ni aucune API permettant à un parrain de faire envoyer un message à une adresse de son choix. | Sans test |

## 13. Indicateurs

- Part des nouvelles agences payantes venues d'un parrain ou d'un partenaire.
- Taux de conversion démo → client des demandes parrainées, comparé aux autres.
- Coût d'acquisition par agence parrainée (avoirs + primes) comparé aux autres canaux.
- Attributions rejetées pour fraude ou doublon, en part du total.
- Nombre de clients qui ont partagé leur lien au moins une fois.

## 14. Décisions et questions ouvertes

Adel a validé les décisions D-PAR-01 à D-PAR-12 et le seuil Q-PAR-01 le 2026-12-28, en retenant chaque fois la proposition de la spec. Q-PAR-02 et Q-PAR-03 restent ouverts.

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-PAR-01 | Un seul programme ou deux ? | Deux programmes séparés, parrainage client et partenaires | 2026-12-28 | Adel |
| D-PAR-02 | Récompense du parrain client ? | Un mois offert en avoir, 12 au plus par période de 12 mois, jamais en argent | 2026-12-28 | Adel |
| D-PAR-03 | Avantage de l'agence filleule ? | Essai de 30 jours au lieu de 14, prix fondateur conservé s'il est ouvert | 2026-12-28 | Adel |
| D-PAR-04 | Forme de la récompense partenaire ? | Prime unique par agence devenue cliente, pas de commission récurrente | 2026-12-28 | Adel |
| D-PAR-05 | Montant de la prime partenaire ? | Un mois du palier choisi par la filleule, au prix public HT | 2026-12-28 | Adel |
| D-PAR-06 | Quand la récompense est-elle acquise ? | Après deux mois payés, ou un an payé puis 60 jours sans remboursement | 2026-12-28 | Adel |
| D-PAR-07 | Règle d'attribution ? | Premier parrain enregistré, lien retenu 90 jours, déclaration en démo avec preuve | 2026-12-28 | Adel |
| D-PAR-08 | Qui peut être partenaire ? | Sociétés et auto-entrepreneurs avec ICE, pas de particuliers | 2026-12-28 | Adel |
| D-PAR-09 | Réseaux d'agences ? | Conditions négociées au cas par cas, hors des règles standard | 2026-12-28 | Adel |
| D-PAR-10 | Cumul avec une prime commerciale interne ? | Une seule récompense par agence filleule, jamais en plus d'une prime commerciale interne | 2026-12-28 | Adel |
| D-PAR-11 | Que livrer au lancement ? | Au lancement, qui n'a plus de date : parrainage client complet ; partenaires suivis à la main dans le back-office ; espace partenaire en phase 2 | 2026-12-28 | Adel |
| D-PAR-12 | Reprise automatique sur remboursement ? | Non : un remboursement est repris à la main par l'équipe ; pas de bouton « Rembourser » dans la facturation. L'impayé est repris tout seul. | 2026-12-28 | Adel |
| Q-PAR-01 | Seuil de versement des primes | 1 000 MAD HT, versement trimestriel (`atlas.referral.payout-threshold-cents` = 100000) | 2026-12-28 | Adel |
| Q-PAR-02 | Bandeau cookies pour le code retenu | Ouvert : avis de l'avocat en phase 0 | — | — |
| Q-PAR-03 | Nom du parrain affiché à la filleule par défaut | Ouvert : lié à D-PAR-07 | — | — |
