# Exigences fonctionnelles : backlog priorisé pour le lancement de mars 2027

> **Type** : Pilotage du périmètre (AS-IS + priorités proposées)  
> **Statut** : **Priorités validées par le produit le 2026-12-14** (« Oui, ça me va »), à partir des décisions du pilotage (lancement en mars 2027 ; marque blanche et IA visibles ; Coop et mobile masqués). **Mise à jour le 2026-12-15** : API publique passée de *Won't* à *Should* pour Zapier et Make, et intégrations des utilisateurs (Gmail, Outlook, agenda, contacts, Drive, OneDrive) ajoutées avant le lancement (CH-015, CH-016).  
> **Source de vérité** : Oui (identifiants et priorités des exigences ; le détail est dans chaque spec)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-25, sur `master` au commit `2a1c879`  
> **Dépendances** : `specs/README.md` (index des specs), `02_regles_metier.md`, `../05_roadmap/00_etat_avancement_mvp.md`

Remplace `01_user_stories_advanced_crm.md` (archivé dans `docs/archive/02_fonctionnel/`).

## 1. Comment lire ce backlog

- Chaque exigence a un identifiant stable `EX-<domaine>-NNN`, défini dans la spec de son domaine. Ce fichier ne recopie pas les exigences : il donne leur priorité et ce qui reste à faire.
- **Priorité MoSCoW pour le lancement** (validée le 2026-12-14) : *Must* (sans elle, on ne lance pas), *Should* (prévue au lancement, mais on peut lancer sans), *Could* (disponible si l'agence l'active), *Won't* (masquée au lancement).
- **État** : Livré, Partiel, À faire, tel que vérifié dans le code à la date ci-dessus.

## 2. Vue par domaine

| Domaine | Préfixe | Spec | Priorité | Exigences | Reste à faire |
|---|---|---|---|---|---|
| Dossiers et CRM de l'agence | — | `03_referentiels_workflows_modulables.md`, `02_regles_metier.md` (SF-03 à écrire) | Must | non numérotées | Écrire SF-03 et numéroter |
| Pipeline démo B2B (vente d'Atlas) | — | `08_workflow_b2b_demo.md`, `09_ui_pro_crm_b2b_demo.md` (SF-04 à écrire) | Must (usage interne) | non numérotées | Fusionner en SF-04 |
| Portail public | POR | SF-01 | Must | EX-POR-001 à 012 | — |
| Vitrine B2B | VIT | SF-02 | Must | EX-VIT-001 à 006 | EX-VIT-004, EX-VIT-006 |
| Publication des annonces | ANN | SF-05 | Must | EX-ANN-001 à 009 | — |
| Propriétaire et bourse aux mandats | — | SF-06 (UC-P1 à UC-P9) | Must | parcours UC-P1 à UC-P9 | Numéroter en EX-PRO |
| Document et signature du mandat | MAN | SF-07 | Must | EX-MAN-001 à 011 | Juriste (blocage en production), EX-MAN-011 |
| Messagerie WhatsApp et SMS | MSG | SF-09 | Must | EX-MSG-001 à 014 | EX-MSG-012 à 014 (compte de l'agence ou compte Atlas avec quota) |
| Modules et paliers | — | SF-08 | Must | — | Prix fondateur à coder |
| Espace client | ECL | SF-12 | Should | EX-ECL-001 à 008 | — |
| Assistants IA | IA | SF-10 | Should (visible) | EX-IA-001 à 012 | Mode actif à décider ; EX-IA-012 en échec en CI |
| Marque blanche | MB | SF-13 | Should (visible, complète : logo, couleurs, domaine) | EX-MB-001 à 007 | EX-MB-005 (certificat à la demande), EX-MB-006 (envoi depuis l'adresse de l'agence) |
| Socle des intégrations et écran Paramètres → Intégrations | INT | SF-15 | Should (vague A, décidé le 2026-12-15) | EX-INT-001 à 017 | Tout ; décisions D-INT-02 à 05 |
| Agenda Google et Outlook | AGD | SF-16 | Should (vague A) | EX-AGD-001 à 011 | EX-AGD-005 à 011 (tous les rôles, Meet et Teams, retour des modifications) |
| E-mail Gmail et Outlook (lecture complète, envoi) | MEL | SF-17 | Should (vague B) | EX-MEL-001 à 016 | Tout ; lecture Gmail réservée aux testeurs jusqu'à la vérification Google et l'audit CASA |
| Import des contacts Google et Microsoft | CTC | SF-18 | Should (vague B) | EX-CTC-001 à 009 | Tout |
| Fichiers Google Drive et OneDrive | FIC | SF-19 | Should (vague B) | EX-FIC-001 à 009 | Tout |
| Parrainage et affiliation | PAR | SF-14 | Should proposé, à valider (parrainage client au lancement, partenaires à la main) | EX-PAR-001 à 021 | Tout : valider les décisions D-PAR-01 à 11, puis développer |
| Neuf, closing, score de conversion, prochaines actions | — | SF-08, SF-10 | Could (module à activer) | EX-IA-008 à 010 | — |
| Coop Habitat | — | SF-11 | Won't (masqué) | — | Gouvernance, FIFO, allocation |
| API publique (pour Zapier, Make et les outils des agences) | API | SF-12, SF-20 | Should (décidé le 2026-12-15 ; était Won't) | EX-API-001 à 017 | EX-API-006, création de leads et événements leads, rendez-vous et annonces, limites par clé, option `addon.public_api` à activer par défaut une fois prête, « Accès API » à remettre sur la vitrine |
| Application mobile | — | — | Won't (masquée) | — | — |
| Applications Zapier et Make | ZAP | SF-20 | Won't au lancement : vague C, juillet à septembre 2027 (décidé le 2026-12-15) | EX-ZAP-001 à 006 | — |
| Applications tierces et OAuth (Authorization Code, Client Credentials, extensions d'écran) | OAU | SF-28 | À décider (brouillon du 2026-12-22, D-OAU-07) | EX-OAU-001 à 021 | Tout |
| HubSpot (import puis envoi au fil de l'eau) | HUB | SF-21 | Won't au lancement : vague C | EX-HUB-001 à 010 | — |
| Google Sheets | SHT | SF-22 | Won't au lancement : vague C | EX-SHT-001 à 007 | — |
| Slack et Microsoft Teams | COL | SF-23 | Won't au lancement : vague C | EX-COL-001 à 007 | — |
| Notion | NTN | SF-24 | Won't au lancement : vague C | EX-NTN-001 à 006 | — |
| Comptabilité de l'agence (Odoo, puis Hisab) | CPT | SF-25 | Won't au lancement : fin juillet à fin octobre 2027, pilote fin octobre (revu le 2026-12-24, D-CPT-13) | EX-CPT-001 à 022 | — |
| Qualité des données (import simulé, doublons, consentement) | QDD | SF-31 | Must pour le lot 1, avant le lancement (décidé le 2026-12-25, CH-020) ; corbeille et fusion après, d'avril à mai 2027 | EX-QDD-001 à 042 | Tout |
| Passeport du bien (preuves datées, comparateur) | PAS | SF-30 | Won't au lancement : mi-juin à mi-juillet 2027, puis 14 jours réservés aux agences (décidé le 2026-12-24) ; les badges actuels restent au lancement | EX-PAS-001 à 025 | Tout |
| Atlas Meeting (réunions d'équipe, absences, visio) | MTG | SF-32 | Won't au lancement (proposé, CH-021) | EX-MTG-001 à 053 | Tout ; décisions D-MTG-05 à 09 |
| Signature qualifiée par prestataire (Q7) | MAN | SF-07 | Won't | EX-MAN-011 | — |

## 3. Ce qui reste à faire avant le lancement

| Exigence | Ce qui manque | Priorité | Qui |
|---|---|---|---|
| EX-QDD-001 à 005, 010 à 014, 020, 030 à 033 | SF-31 lot 1 : téléphone normalisé et e-mail comparés partout, simulation de chaque import, preuve de consentement dans la langue affichée, messages de suppression (janvier 2027) | Must | Développement |
| EX-MAN-007 | Faire valider le modèle de mandat par un juriste, puis passer `ATLAS_MANDATE_TEMPLATE_VALIDATED=true` | Must | Produit (juriste à trouver) |
| EX-MSG-013 | Écrire la procédure d'installation WhatsApp d'une nouvelle agence | Must | Produit |
| EX-MSG-012, 014 | Deux façons d'envoyer (décidé le 2026-12-14) : compte de l'agence (livré, hors quota) ou compte Atlas avec quota inclus. Quotas validés (SF-08) ; compteur mensuel et mode « compte Atlas » livrés (PR #142, migration V197) ; reste à ouvrir les comptes Meta et Twilio d'Atlas et à brancher le paiement du pack | Must | Produit, puis développement |
| EX-MB-005, 006 | Délivrer le certificat du domaine propre à la demande sur le serveur web, et envoyer les e-mails depuis l'adresse de l'agence ; couleurs, domaine et écran d'administration livrés (PR #143) | Should | Développement |
| EX-IA-009, 010 | Décider quand passer en mode actif | Could | Produit |
| SF-03, SF-04 | Écrire les specs du CRM et du pipeline démo | Should | Documentation |
| EX-API-006 à 017 | Livrée en décembre 2026 (SF-20, lots 3.1 à 3.5 : création de leads, événements, limites par clé, documentation `/biz/api`, `addon.public_api` actif par défaut) ; restent les applications Zapier et Make en vague C | Should | Fait (constaté le 2026-12-25) |
| Intégrations A et B (SF-15 à SF-19) | Socle commun des connexions et écran unique (janvier), puis Gmail et Outlook, contacts, Drive et OneDrive (février). Décisions ouvertes dans chaque spec, § 14. Vérification Google, audit CASA et vérification d'éditeur Microsoft à lancer dès le choix du domaine | Should | Produit (démarches), puis développement |
| EX-PAR-001 à 021 | Valider les onze décisions de SF-14 § 14, faire relire les conditions du programme et le contrat d'apporteur d'affaires par l'avocat, ajouter la finalité à la déclaration CNDP, puis développer la phase 1 | Should (proposé) | Produit, puis développement |

## 4. Traçabilité

Chaque spec relie ses exigences aux tests qui les vérifient (section « Critères et tests »). Une exigence sans test le dit dans sa colonne État.

Vue d'ensemble : `04_qa_prod/03_matrice_tracabilite.md` (tests par domaine, générée par `scripts/docs/generer_matrice_tracabilite.py`) et `04_qa_prod/02_criteres_acceptation.md` (critères `CA-` reliés à un test nommé).
