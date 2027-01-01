# Spécifications fonctionnelles (SF)

Une spec par domaine, sur le gabarit `docs/atlas-immobilier/_gabarits/spec_fonctionnelle.md`. Les priorités pour le lancement sont dans `../01_exigences.md`.

| Spec | Domaine | Type | Au lancement |
|---|---|---|---|
| SF-01 [Portail public](SF-01_portail_public.md) | Recherche, fiches, contact, visites, alertes, prix, vérification | AS-IS | Visible |
| SF-02 [Vitrine B2B](SF-02_vitrine_b2b.md) | Site `/biz`, tarifs, démo | AS-IS | Visible |
| SF-03 [Dossiers et CRM](SF-03_dossiers_crm.md) | Lead, contact, société, campagne, opportunité, client, compte, bien et dossier ; workflow, conversion, rôles, imports et import guidé, « mes dossiers », consentement, expérience par type | AS-IS + TO-BE (brouillon ; 51 exigences faites sur 57, import guidé codé le 2026-12-28 ; restent l'import Google et Outlook de SF-18 et le lot 5 de l'expérience par type du § 4.9, dont les lots 1 à 4 sont codés le 2026-12-31) | Visible |
| SF-04 [Pipeline démo B2B](SF-04_pipeline_demo_b2b.md) | Demande de démo de la vitrine, pipeline `CRM_LEAD_B2B_DEMO`, écran « Demandes de démo » | AS-IS + TO-BE (brouillon, décisions du 2026-12-27 ; toutes les exigences faites le 2026-12-28) | Interne |
| SF-05 [Publication des annonces](SF-05_publication_annonces.md) | Cycle de vie, qualité, import, diffusion | AS-IS | Visible |
| SF-06 [Propriétaire et bourse aux mandats](SF-06_proprietaire_bourse_mandats.md) | Parcours UC-P1 à UC-P9 | AS-IS + TO-BE | Visible |
| SF-07 [Document et signature du mandat](SF-07_mandat_signature.md) | Signature électronique simple | AS-IS | Bloquée en production (juriste) |
| SF-08 [Modules et paliers](SF-08_modules_paliers.md) | Catalogue, prix, prix fondateur | AS-IS | — |
| SF-09 [Messagerie WhatsApp et SMS](SF-09_messagerie_whatsapp.md) | Canaux, fenêtre de 24 h, modèles | AS-IS | Visible |
| SF-10 [Assistants IA](SF-10_assistants_ia.md) | Pitch, appariement, photos, score | AS-IS | Visible |
| SF-11 [Coop Habitat](SF-11_coop_habitat.md) | Groupements d'habitat | AS-IS partiel + TO-BE | Masqué |
| SF-12 [API publique et espace client](SF-12_api_publique_portail_client.md) | Clés, webhooks, flux, espace client | AS-IS (doc publique `/biz/api` en ligne) | API prévue au lancement (suite dans SF-20), espace client visible |
| SF-13 [Marque blanche](SF-13_marque_blanche.md) | Logo, couleurs, domaine, expéditeur des e-mails | AS-IS, domaine propre éteint (`ATLAS_CUSTOM_DOMAINS_CNAME_TARGET` vide) | Fait dans le code ; le domaine propre s'ouvre quand le domaine d'Atlas est choisi et le fournisseur des certificats réglé (§ 7 de la spec). Mentions légales d'Atlas : avec le juriste |
| SF-14 [Parrainage et affiliation](SF-14_parrainage_affiliation.md) | Lien et code de parrainage, partenaires, récompenses, écrans | TO-BE, construit et éteint (`ATLAS_REFERRAL_ENABLED=false`) ; décisions validées le 2026-12-28 | Parrainage client au lancement (sans date) ; partenaires suivis à la main, espace partenaire en phase 2 |
| SF-15 [Socle des intégrations](SF-15_socle_integrations.md) | Connexions des membres et de l'agence, jetons, états, écran Paramètres → Intégrations, écran de la plateforme | TO-BE (brouillon), 14 exigences faites sur 17 | Vague A, janvier 2027 |
| SF-16 [Agenda Google et Outlook](SF-16_agenda.md) | Rendez-vous dans l'agenda, plages occupées, Meet et Teams | AS-IS | Livré (11/11), le 2026-12-29 |
| SF-17 [E-mail Gmail et Outlook](SF-17_email_gmail_outlook.md) | Lecture, rattachement aux dossiers, envoi, boîte de l'agence | TO-BE (brouillon ; lot 1 lecture et rattachement codé le 2026-12-29, 10 exigences faites sur 16 ; envoi au lot 2, boîte de l'agence au lot 3) | Vague B ; lecture Gmail limitée aux testeurs jusqu'à la vérification Google et l'audit CASA |
| SF-18 [Import des contacts](SF-18_import_contacts.md) | Google Contacts, contacts Outlook | TO-BE (brouillon) | Vague B |
| SF-19 [Fichiers Drive et OneDrive](SF-19_fichiers_drive_onedrive.md) | Lien ou copie dans le dossier, dépôt dans le cloud | TO-BE (brouillon) | Vague B |
| SF-20 [API publique ouverte, Zapier et Make](SF-20_api_publique_zapier_make.md) | Création de leads, événements, limites par clé ; applications Zapier et Make | TO-BE (brouillon) | API en vague B2 (peut glisser) ; Zapier et Make en vague C |
| SF-21 [HubSpot](SF-21_hubspot.md) | Import, puis envoi des nouveaux leads | TO-BE (brouillon) | Vague C, juillet à septembre 2027 |
| SF-22 [Google Sheets](SF-22_google_sheets.md) | Feuille tenue à jour par Atlas | TO-BE (brouillon) | Vague C |
| SF-23 [Slack et Microsoft Teams](SF-23_slack_teams.md) | Alertes dans les canaux de l'équipe | TO-BE (brouillon) | Vague C |
| SF-24 [Notion](SF-24_notion.md) | Base Notion tenue à jour, pages liées aux dossiers | TO-BE (brouillon) | Vague C |
| SF-25 [Comptabilité de l'agence](SF-25_comptabilite_agence.md) | Factures d'honoraires et avoirs émis par le logiciel comptable de l'agence (Odoo, puis Hisab), règlements saisis dans Atlas, revue des rejets | TO-BE (brouillon) | Après le lancement, avril à juin 2027, pilote fin juin |
| SF-26 [Console plateforme](SF-26_console_plateforme.md) | Espace `/plateforme`, journal, suspension, rôle modérateur ; puis création d'agence, signalements, accueil | AS-IS, lots 1 à 4 sur `master` | Lots 1 et 2 avant mars 2027 |
| SF-27 [Amélioration de l'IA](SF-27_amelioration_ia.md) | Preuves, liste blanche des champs, journal des appels, assistant branché, fusion d'ml-service, modèle d'absences | Lots 0 à 3 écrits | Annexe IA à rédiger par le juriste |
| SF-28 [Applications tierces et OAuth](SF-28_applications_tierces_oauth.md) | Applications privées et publiques, autorisation OAuth au nom d'un membre ou de l'agence, retrait, suivi | TO-BE, lots 4.1 à 4.4 sur `master`, lot 4.5 (applications privées, V257) en PR | Suite : les applications publiques (EX-OAU-002, 004), puis la page des éditeurs (EX-OAU-021) |
| SF-29 [Connexion MCP et fournisseurs d'IA](SF-29_mcp_et_fournisseurs_ia.md) | Serveur MCP pour Claude et ChatGPT, fournisseur d'IA par défaut ou clé propre à l'agence | AS-IS | Essais avec de vrais comptes à faire |
| SF-30 [Passeport du bien](SF-30_passeport_du_bien.md) | Preuves datées par annonce à la place des badges « vérifié », confirmation de disponibilité, comparateur de deux biens, liste « À vérifier » | TO-BE (brouillon, décisions prises) | Après le lancement : mi-juin à mi-juillet 2027, puis 14 jours réservés aux agences avant d'être public |
| SF-31 [Qualité des données](SF-31_qualite_des_donnees.md) | Import simulé avant écriture, doublons sur téléphone normalisé et e-mail, fusion de dossiers, corbeille de 14 jours, preuve de consentement dans la langue affichée | AS-IS (lot 1, 16 exigences faites sur 17) + TO-BE (lots 2 et 3) | Lot 1 fait ; corbeille et fusion ensuite |
| SF-32 [Atlas Meeting](SF-32_atlas_meeting.md) | Réunions d'équipe planifiées ou immédiates, absences, salle de visio dans Atlas (LiveKit hébergé, ADR 0016), décisions, actions ajoutées aux tâches | TO-BE (brouillon) ; lots 0 à 6 faits, module coupé par défaut, serveur de visio à commander | Après le lancement (proposé, CH-021) |
| SF-33 [Agents IA](SF-33_agents_ia.md) | Assistant du portail, suivi des leads, estimation, diffusion, écran Agents IA, volet plateforme | AS-IS (lots A0, 0, 1 et début du lot 2) + TO-BE (brouillon) | Assistant sans IA éteint par défaut, ouvert agence par agence, présent dès l'accueil, avec plafond du jour, recherche bornée par le serveur et accord qui nomme l'annonceur ; écran Agents IA : cartes, allumage, réglages, essai de l'assistant du portail et historique, modules coupés par défaut ; suite après le lancement |
