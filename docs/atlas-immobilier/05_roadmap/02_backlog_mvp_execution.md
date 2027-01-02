# Backlog — Exécution MVP (Portail + Biz + Pro)

> **Statut**: Source de vérité (ordre de travail)  
> **Dernière vérification**: 2026-12-14, sur `master` au commit `1ceacaea` (section « Vers le lancement » ajoutée)  
> **Dépendances**:  
- `docs/atlas-immobilier/05_roadmap/00_etat_avancement_mvp.md` (l’existant)  
- `docs/atlas-immobilier/04_qa_prod/02_criteres_acceptation.md` (critères d’acceptation)  
- `docs/atlas-immobilier/05_roadmap/01_roadmap_jalons.md` (jalons jusqu’au lancement)

Objectif : rendre la plateforme vendable à une **deuxième agence**. L’ordre ci-dessous a été fixé le 2026-11-23 après la relecture specs vs code. Chaque étape = une branche partant de `master`.

## Ordre de travail

| # | Étape | Contenu | Critères E2E | État |
|---|---|---|---|---|
| 1 | Doc réalignée | État d’avancement réécrit, archive déplacée, contradictions corrigées, règles de consentement | — | Fait (branche `docs/cleanup-specs`) |
| 2 | ADR 0004 — statut de dossier | Modèle unique `case_type` + `status_code` piloté par `WorkflowDefinition` ; plan de migration depuis l’enum `DossierStatus` | — | Fait : phases A et B (phase C à venir) |
| 3 | Leads publics multi-agences | Le lead prend l’`org_id` de l’annonce ; endpoint public de détail d’annonce ; test avec deux agences | B3, B4 | Fait |
| 4 | Publication gouvernée | Statuts `DRAFT → PUBLISHED → SUSPENDED → ARCHIVED` (fusion de `ACTIVE`/`PAUSED`), score de qualité + champs manquants, minimum de photos, score de doublon (`brain/dupli`) + override manager | A1–A6, B1 | Fait |
| 5 | Signalements et modération | Entité de signalement, envoi depuis le portail, liste Pro, clôture, suspension de l’annonce | B5+ | Fait |
| 6 | Rôles d’agence | `MANAGER` et `AGENT` (Keycloak), filtre « mes dossiers », réassignation réservée au manager | — | Fait |
| 7 | Pipeline B2B, modules, Coop | Pipeline B2B démo (`CRM_LEAD_B2B_DEMO`), feature flags appliqués côté API, écrans Coop | — | Fait (+ stabilisation, branche `chore/release-stabilization`) |
| 8 | Cas d'usage n°1 — lot A : propriétaire autonome | Rôle `OWNER`, table `organization`, organisation personnelle, code à usage unique, bien (`property`), annonce du propriétaire avec modération a priori, leads et visites dans l'espace propriétaire (spec `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md`, ADR 0005) | PA-1 à PA-4, PA-5 | Fait (branches `feat/uc-proprietaire-lot-a` et `feat/uc-proprietaire-lot-a-messagerie`) ; reste le rappel de visite |
| 9 | Cas d'usage n°1 — lot B : bourse aux mandats | Demande d'accompagnement ouverte ou directe (bien privé possible), annuaire et profils d'agence, zones, bourse, propositions, messagerie masquée, mandat, dossier `CRM_MANDATE_*`, exclusivité | PB-1 à PB-8 | Fait (branche `feat/uc-proprietaire-lot-b`) ; restent le document de mandat et la signature en ligne |
| 10 | Cas d'usage n°1 — lot C : matching et suivi | Score agents ↔ demande, invitations, acquéreurs compatibles de l'agence, suivi du mandat par le propriétaire, avis, badges, quotas | PC-1 à PC-4 | Fait (branche `feat/uc-proprietaire-lot-c`), avec les alertes aux agences et les offres ; Q7 toujours ouverte |

## Vers le lancement (ordre proposé le 2026-12-14)

Les étapes 1 à 10 ci-dessus sont livrées. Ce qui reste avant le lancement de mars 2027, rattaché aux jalons de `01_roadmap_jalons.md` :

| # | Étape | Contenu | Jalon | État |
|---|---|---|---|---|
| 11 | Prix fondateur, quota de messages, marque blanche complète, vitrine sans « Accès API » | PR #139, #140, #142, #143 (migrations V196 à V198) | J0 | Fait, non déployé |
| 12 | Déploiement automatique opérationnel | Secret de déploiement, migrations en attente lancées à la main (dont V192 à V198), premier déploiement réussi | J1 | À faire (Adel) |
| 13 | Exploitation | Sauvegarde hors serveur testée, alertes reçues, dépôt privé, domaine définitif | J1 | À faire |
| 14 | Tests frontend en CI | Jobs Node passés à la version 22, specs Vitest rétablies ; parcours Playwright verts | J1 | À faire |
| 15 | Conformité | Avocat (mandat), juriste (pages légales, CNDP, durées de conservation) | J2 | À faire : personnes à trouver |
| 16 | Messages par le compte Atlas | Comptes Meta et Twilio d’Atlas, procédure d’installation WhatsApp (EX-MSG-013), paiement du pack | J2 | À faire |
| 17 | Marque blanche : finitions | Certificat du domaine propre à la demande, envoi des e-mails depuis l’adresse de l’agence | J3 | À faire |
| 18 | Specs manquantes | SF-03 (CRM) et SF-04 (pipeline démo) | J3 | À faire |
| 19 | Pilote | 2 ou 3 agences en conditions réelles, retours traités | J3 | À faire |
| 20 | Parrainage et affiliation (proposé) | Valider les décisions de SF-14 § 14, conditions et contrat relus par l'avocat, finalité ajoutée à la CNDP, pages vitrine derrière un drapeau ; puis parrainage client et suivi manuel des partenaires (phase 1) | J2 pour les textes, J4 pour la phase 1 | À faire : décisions à prendre |
| 21 | Intégrations des utilisateurs, vague A (SF-15, SF-16) | Socle commun des connexions (jetons chiffrés, renouvellement, état « à reconnecter »), écran unique Paramètres → Intégrations, agenda repris avec Meet et Teams ; démarches Google et Microsoft lancées dès le choix du domaine | J1 à J3 (janvier 2027) | À faire |
| 22 | Intégrations des utilisateurs, vague B (SF-17 à SF-19) | Gmail et Outlook en lecture complète et en envoi, import des contacts, Drive et OneDrive ; lecture Gmail réservée à des testeurs jusqu'à la vérification Google et l'audit CASA | J3 (février 2027) | À faire |
| 23 | API publique (CH-015, SF-20) | EX-API-006, création de leads, événements leads, rendez-vous et annonces, limites par clé ; activer `addon.public_api` par défaut, remettre « Accès API » sur la vitrine | J4 | Fait (SF-20, lots 3.1 à 3.5, constaté le 2026-12-25) |
| 24 | Intégrations des utilisateurs, vague C (SF-20 à SF-24) | Applications Zapier et Make, HubSpot (import puis envoi), Google Sheets, Slack et Teams, Notion | Après J4 (juillet à septembre 2027, CH-018) | À faire |
| 25 | Module comptable des agences (SF-25) | Connexion Odoo, correspondances, demandes de facture d'honoraires, avoirs, règlements, file d'envoi sans doublon, revue des rejets ; Hisab en fin d'année | Après J4 (fin juillet à fin octobre 2027, pilote fin octobre, CH-019) | À faire |
| 26 | Console plateforme (SF-26) | Lot 1 : espace `/plateforme`, modérateur, journal, suspension. Lot 2 : création complète d'une agence, fiche agence, accès support. Lot 3 : signalements traités par Atlas. Lot 4 : accueil « À traiter » | Lots 1 et 2 : J3 ; lots 3 et 4 ensuite | Fait (branches `feat/console-plateforme-lot1` à `-lot4`) |
| 27 | Passeport du bien (SF-30) | Preuves datées par annonce, confirmation de disponibilité, cases « vu » après visite, comparateur, liste « À vérifier » ; badges « vérifié » remplacés ; 14 jours réservés aux agences puis mise en service pour toutes | Après J4 (mi-juin à mi-juillet 2027, CH-019) | À faire |
| 28 | Qualité des données, lot 1 (SF-31) | Téléphone normalisé et e-mail comparés partout, numéros existants normalisés, propriétaire reconnu à l'import ; simulation de chaque import et parcours leads aligné sur celui des annonces ; preuve de consentement dans la langue affichée ; messages de suppression | J1 (janvier 2027, en premier, CH-020) | À faire |
| 29 | Qualité des données, lots 2 et 3 (SF-31) | Corbeille de 14 jours, liste « Doublons possibles » et fusion, annulation d'un import ; domaines de messagerie personnelle avec SF-21 | Après J4 (avril à mai 2027 ; domaines avec la vague C, CH-020) | À faire |
| 30 | Atlas Meeting (SF-32, ADR 0016) | Absences et réunions d'équipe, agenda occupé, salle de visio LiveKit, compte rendu et actions vers Tâches ; plan : `docs/superpowers/plans/2026-12-28-atlas-meeting.md` | Après J4 (proposé, CH-021) | Lots 0 à 6 faits ; ouverture à décider (D-MTG-06, D-MTG-07) |
| 31 | Agents IA (SF-33) | Assistant du portail, suivi des leads, estimation du bien, diffusion des annonces, écran Agents IA, volet plateforme ; neuf lots et 21 demandes de fusion ; plan : `05_roadmap/06_plan_sf33_agents_ia.md` ; maquette : `frontend/design-system-source/agents-ia.html` | Après J4 (proposé, CH-022) | Lot A0 fait (assistant sans IA, éteint par défaut) ; lot 0 fait (documents, maquette, passage de main écrit par le serveur) ; lot 1 fait (écran des cartes, allumage, réglages, essai de l'assistant du portail, historique, parcours 51 ; chiffres et « à traiter » avec le lot de chaque agent IA) ; lot 2 en cours (première demande de fusion : interrupteur de l'agence pour les passages de main, plafond du jour, recherche bornée par le serveur ; deuxième, en cours : assistant sur l'accueil, en-tête qui dit qui parle, « Être recontacté(e) » à chaque étape, accord qui nomme l'annonceur et sa version dans la preuve, seconde demande qui complète le dossier ouvert, badge « Vérifié Atlas », rappel avant le passage de main, signalement depuis la conversation reçu par le modérateur avec son origine ; troisième : langues du réglage, textes arabes relus pour la cohérence, parcours 52 et axe à 390 px de droite à gauche ; reste la relecture de l'arabe par un locuteur natif) ; lot 3 fait (contrôle sans IA des annonces publiées, alertes de photos, de champ vide d'un flux, de doublon et de prix hors fourchette, onglet « Alertes » de la fiche, ignorer avec un motif ; puis contrôle de nuit, liste des alertes de l'agence, notification d'une alerte grave, « Dépublier », chiffres de la carte, module ouvert) ; lot 4 fait (première demande de fusion : estimation sans IA à partir des annonces comparables, règles de correction en version 1, fiabilité, autres annonceurs réduits au quartier, à la surface et au prix au m², onglet « Estimation » de la fiche d'annonce, parcours 56 ; seconde : argumentaire gardé avec l'estimation, texte d'un modèle écarté s'il cite autre chose que le calcul, avis de valeur en PDF fabriqué dans le navigateur aux couleurs de l'agence, trace des téléchargements, repère de prix du particulier vérifié ; le module reste coupé par défaut jusqu'à D-AGT-21) ; lot 4.3 fait (première demande faite : une seule lecture des annonces comparables pour l'estimation, le repère de prix et l'alerte de prix ; deuxième demande faite : estimation du bien d'une demande de mandat, fourchette reprise dans la proposition, mention lue par le particulier, parcours 57 ; troisième demande, première partie faite : une agence en essai estime sans IA générative, niveau Essentiel refusé sur les sept routes, module coupé sans perte, EX-AGT-098, 099 et 128 ; ouverture par défaut fusionnée le 2027-01-01 à la demande d'Adel, sans la semaine des agences pilotes prévue par D-AGT-24, EX-AGT-097 ; décisions du lot arrêtées le 2027-01-01 : D-AGT-13, 21 à 25, D-AGT-09 et 14 pour l'estimation) ; lot 6 fait avant le lot 5, faute d'approbation connue des modèles par Meta (première demande écrite le 2027-01-02 : réglages de l'assistant du portail commun par l'équipe Atlas, table `portal_assistant_settings`, journal, parcours 58 ; seconde demande écrite le 2027-01-02 : neutralité entre annonceurs au seuil de 20 points sur 30 jours, D-AGT-17 arrêtée pour la neutralité, volumes et requêtes d'IA par agence, ligne « À traiter » ; le coût en dirhams attend D-AGT-15) ; lot 5 en cours (première demande écrite le 2027-01-02 : plan de suivi proposé à la place du brouillon de relance, tables `follow_up_plan` et `follow_up_step`, lecture dans « Relances et visites » et dans le dossier, écarter, parcours 60 ; rien ne part avant la validation, qui arrive avec la demande suivante) ; les autres D-AGT et T-AGT-01 à 09 à décider |

## Décisions ouvertes (hors chemin critique)
- WhatsApp : autoriser un pitch dans la fenêtre de 24 h d’un message client.
- WhatsApp : accepter un « OUI » dans la conversation comme opt-in.
- Cas d'usage n°1 : questions Q5 à Q8 de `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` § 17.
- Parrainage et affiliation : décisions D-PAR-01 à D-PAR-11 de `02_fonctionnel/specs/SF-14_parrainage_affiliation.md` § 14 (propositions à valider).

## Definition of Done (global)
- Critères d’acceptation satisfaits et reliés à un test : `docs/atlas-immobilier/04_qa_prod/02_criteres_acceptation.md`.
- Tests backend H2 verts ; test d’isolation à deux agences pour tout flux public (deux agences et un propriétaire à partir de l'étape 8).
- Audit events sur les actions sensibles (publication, suspension, réassignation, décision de modération).
- `00_etat_avancement_mvp.md` mis à jour dans la même branche.
