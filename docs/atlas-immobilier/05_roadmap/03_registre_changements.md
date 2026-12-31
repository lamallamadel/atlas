# Registre des changements de périmètre

> **Type** : Référence  
> **Statut** : Validé  
> **Source de vérité** : Oui, pour les changements de périmètre, de priorité ou d'organisation décidés depuis le 2026-12-14  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-25  
> **Dépendances** :  
- `docs/adr/` (décisions techniques), `02_fonctionnel/01_exigences.md` (priorités), `01_roadmap_jalons.md`

Un changement de périmètre est une décision qui ajoute, retire ou décale une fonction, ou change la façon de livrer. Chaque ligne dit qui l'a décidé, son effet et où il est livré. Une décision technique durable a aussi son ADR. Les décisions commerciales détaillées restent dans le journal des décisions du pilotage, hors dépôt.

Pour proposer un changement : l'écrire ici avec l'état « Proposé », puis le passer à « Accepté » ou « Refusé » avec la date.

| Id | Date | Changement | Décidé par | Effet | État | Livré dans |
|---|---|---|---|---|---|---|
| CH-001 | 2026-12-14 | Coop Habitat coupée par défaut au lancement | Adel | Module masqué, réactivable par agence | Accepté | PR #135 |
| CH-002 | 2026-12-14 | API publique coupée par défaut au lancement | Adel | Option `addon.public_api` masquée | Accepté | PR #135 |
| CH-003 | 2026-12-14 | Applications mobiles masquées au lancement ; compilées seulement à la main | Adel | Workflows mobiles lancés à la main | Accepté | PR #135 |
| CH-004 | 2026-12-14 | Migrations de base lancées à la main en production | Adel | Le déploiement s'arrête s'il reste une migration ; script `infra/scripts/migrate-postgres.sh` | Accepté | ADR 0007, PR #135 |
| CH-005 | 2026-12-14 | Un seul pipeline : GitHub Actions ; ancien pipeline GitLab retiré | Adel | Déploiement depuis `master` seulement | Accepté | ADR 0011, PR #135 |
| CH-006 | 2026-12-14 | Un seul environnement (pas de démo séparée de la production) | Adel | Les comptes de démonstration sont à séparer avant la première agence | Accepté | Pilotage |
| CH-007 | 2026-12-14 | Priorités MoSCoW du lancement | Adel | Must, Should, Could et Won't fixés | Accepté | `02_fonctionnel/01_exigences.md`, PR #137 |
| CH-008 | 2026-12-14 | Marque blanche complète au lancement : logo, couleurs, domaine propre | Adel | Couleurs, domaine et écran d'administration à construire | Accepté | SF-13, PR #143 |
| CH-009 | 2026-12-14 | Messages WhatsApp et SMS : compte de l'agence (hors quota) ou compte Atlas avec un quota inclus par palier | Adel | Compteur mensuel, pack de surplus, comptes Atlas à ouvrir | Accepté | SF-08, SF-09, PR #138, #142 |
| CH-010 | 2026-12-14 | Prix fondateur pour les premières agences | Adel | Remise sur les 12 premiers mois, affichée sur la page Tarifs | Accepté | SF-08, PR #140, #139 |
| CH-011 | 2026-12-14 | « Accès API » retiré de la vitrine | Adel | La vitrine n'annonce que ce qui est disponible | Accepté | PR #139 |
| CH-012 | 2026-12-14 | Questions Q5 à Q8 du cas d'usage propriétaire tranchées | Adel | Code par WhatsApp puis SMS ; modération par l'équipe Atlas en 4 heures ouvrées ; pas de statistique entre agences au lancement ; l'agence choisit qui paie la commission (le vendeur par défaut) | Accepté | SF-06 |
| CH-013 | 2026-12-14 | Lancement commercial en mars 2027 | Adel | Jalons J0 à J6 | Accepté | `01_roadmap_jalons.md` |
| CH-014 | 2026-12-15 | Module de parrainage client et programme partenaires | Adel (demande) | Nouvelle spec SF-14, 21 exigences, 9 écrans ; onze décisions proposées, à valider | Proposé | SF-14 |
| CH-015 | 2026-12-15 | API publique avancée au lancement (Should, était Won't), pour Zapier et Make ; remplace CH-002 une fois l'API prête | Adel | Création de leads, événements, limites par clé, documentation ; `addon.public_api` activée par défaut et « Accès API » remis sur la vitrine quand elle est prête | Accepté | `02_fonctionnel/01_exigences.md`, SF-12, SF-20 |
| CH-016 | 2026-12-15 | Intégrations des utilisateurs : Gmail et Outlook en lecture complète, agenda, contacts, Drive et OneDrive avant le lancement ; HubSpot (import puis envoi au fil de l'eau), Sheets, Slack, Teams, Notion, Zapier et Make d'avril à juin 2027 | Adel | Écran unique Paramètres → Intégrations ; audit CASA annuel pour la lecture Gmail ; vérifications Google et Microsoft à faire au nom d'Adel dès le choix du domaine | Accepté | `02_fonctionnel/01_exigences.md`, SF-15 à SF-24, plan des intégrations (pilotage, hors dépôt) |
| CH-017 | 2026-12-15 | Module comptable des agences : factures d'honoraires et avoirs émis par le logiciel de chaque agence (Odoo d'abord, Hisab ensuite), règlements saisis dans Atlas, inclus dans `addon.integrations`, nouveau rôle comptable | Adel | Atlas ne numérote jamais une facture ; une facture attend quand le logiciel est en panne ; période clôturée en revue manuelle ; échanges gardés 24 mois ; TVA et comptes à confirmer par un comptable | Accepté | SF-25, architecture du module (pilotage, hors dépôt) |
| CH-018 | 2026-12-15 | « Intégrations d'abord » : vagues A, B et API publique avant le lancement ; module comptable d'avril à juin 2027 ; vague C décalée à juillet à septembre 2027 (modifie CH-016) | Adel | Le module comptable passe après le lancement (« Avant mars » remplacé le même jour) | Accepté | SF-15, SF-20 à SF-25, jalons, backlog |
| CH-019 | 2026-12-24 | Passeport du bien : preuves datées à la place des badges « vérifié », construit de mi-juin à mi-juillet 2027, 14 jours réservés aux agences puis mise en service pour toutes, sans pilote ; module comptable décalé à fin juillet à fin octobre 2027 (modifie CH-018) | Adel | Badges actuels gardés au lancement ; contrôle du titre foncier gardé avec un texte qui dit ce qu'il prouve ; « Agence contrôlée par Atlas (RC et ICE) » remplace « vérifié » sur la vitrine | Accepté | SF-30, SF-25, exigences, jalons, backlog |
| CH-020 | 2026-12-25 | Qualité des données (SF-31) : lot 1 avant le lancement, en janvier 2027 et en premier (doublons de base, import simulé, preuve de consentement, messages de suppression) ; corbeille de 14 jours et fusion de dossiers d'avril à mai 2027 ; une seule spec | Adel | La suppression reste définitive au lancement ; l'import des contacts (SF-18) reprend le contrôle des doublons et la simulation du lot 1 ; l'API publique de la vague B2 est déjà livrée (SF-20, lots 3.1 à 3.5) | Accepté | SF-31, SF-18, SF-21, SF-27, exigences, jalons, backlog |
| CH-021 | 2026-12-28 | Atlas Meeting (SF-32) : réunions d'équipe, absences et visio dans Atlas, serveur LiveKit hébergé par nous, équipe seule, sans enregistrement ; après le lancement de mars 2027 | Adel pour le périmètre ; date proposée | Un serveur de visio à commander et à exploiter ; déclaration CNDP à compléter ; Meet et Teams gardés pour les rendez-vous client (SF-16) | Proposé | SF-32, ADR 0016, exigences, jalons, backlog |
| CH-022 | 2026-12-31 | Agents IA (SF-33) : quatre agents IA (assistant du portail, suivi des leads, estimation, diffusion), un écran Agents IA et un volet plateforme ; chaque agent sort d'abord sans IA, un membre valide ce qui part ; neuf lots, 46 à 71 jours, après le lancement de mars 2027 | Adel pour le périmètre ; ordre et dates proposés | Modèles WhatsApp de suivi à déposer chez Meta ; déclaration CNDP et transfert à l'étranger avant l'IA sur le portail ; relecture de l'avocat (annexe IA, accord, durées, nom de l'assistant) ; D-AGT-05 à 20 ouvertes | Proposé | SF-33, plan `06_plan_sf33_agents_ia.md`, maquette, jalons, backlog |
