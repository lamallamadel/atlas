# Roadmap par jalons, jusqu'au lancement et la première année

> **Type** : TO-BE  
> **Statut** : Proposé : les dates intermédiaires sont des propositions à valider  
> **Source de vérité** : Oui, pour les jalons ; l'ordre détaillé du travail est dans `02_backlog_mvp_execution.md`  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `1ceacaea`  
> **Dépendances** :  
- `00_etat_avancement_mvp.md` (ce qui existe), `02_backlog_mvp_execution.md` (ordre du travail)  
- `02_fonctionnel/01_exigences.md` (priorités MoSCoW validées le 2026-12-14)  
- `04_qa_prod/04_checklist_mise_en_production.md` (conditions du lancement)

Cette roadmap remplace celle par sprints de janvier 2026, dont les sprints A à H sont tous livrés (sécurité et isolation, workflow des dossiers, consentements, messagerie, audit, reporting, assistants IA et WhatsApp). Elle part de deux décisions du 2026-12-14 : **lancement commercial en mars 2027**, et **50 agences clientes 12 mois après**.

## 1. Jalons

| Jalon | Date | Ce qui doit être vrai | État au 2026-12-14 |
|---|---|---|---|
| J0 : fonctions du lancement livrées | Décembre 2026 | Les exigences « Must » de `02_fonctionnel/01_exigences.md` livrées : CRM, portail, annonces, espace propriétaire, mandat, WhatsApp, vitrine | Atteint, sauf la signature en ligne (attend l'avocat) et l'installation des comptes Atlas pour les messages |
| J1 : production prête | Mi-janvier 2027 (proposé) | Déploiement automatique qui fonctionne, sauvegarde hors serveur testée, alertes reçues par quelqu'un, dépôt privé, domaine choisi | En cours : secret de déploiement, dépôt privé et domaine à faire |
| J2 : conformité | Fin janvier 2027 (proposé) | Avocat et juriste trouvés, modèle de mandat relu, pages légales publiées, déclaration CNDP faite | À faire : avocat et juriste à trouver |
| J3 : pilote | Février 2027 (proposé) | 2 ou 3 agences utilisent la plateforme en conditions réelles ; leurs retours sont traités ; parcours Playwright verts | À faire |
| J4 : lancement commercial | Mars 2027 | Checklist de lancement cochée, offre fondateur ouverte, vitrine publique | Date décidée le 2026-12-14 |
| J5 : bilan à 6 mois | Septembre 2027 | Nombre d'agences et usage comparés à l'objectif | Objectif intermédiaire [à compléter] |
| J6 : objectif à 12 mois | Mars 2028 | 50 agences clientes | Décidé le 2026-12-14 |

## 2. Après le lancement

À ordonner après le pilote, selon les retours des agences :
- espace client, assistants IA en mode actif ;
- Coop Habitat (coupée au lancement), applications mobiles (masquées au lancement) ;
- qualité des données, SF-31 lots 2 et 3 : corbeille de 14 jours et fusion de dossiers d'avril à mai 2027, annulation d'un import en mai, domaines de messagerie personnelle avec HubSpot (CH-020) ; le lot 1 est fait avant le lancement, en janvier ;
- passeport du bien, de mi-juin à mi-juillet 2027, montré 14 jours aux seules agences puis public pour toutes (CH-019, SF-30) ;
- Atlas Meeting, réunions d'équipe, absences et visio (SF-32, ADR 0016) : dates à décider (proposé, CH-021) ;
- agents IA (SF-33) : suite de l'assistant du portail, écran Agents IA, diffusion, estimation, suivi des leads, volet plateforme, puis IA sur le portail ; neuf lots, 46 à 71 jours, plan dans `06_plan_sf33_agents_ia.md` ; dates à décider (proposé, CH-022) ;
- module comptable des agences, de fin juillet à fin octobre 2027 avec un pilote fin octobre (CH-019) : factures d'honoraires émises par le logiciel de l'agence (Odoo, puis Hisab en fin d'année), règlements saisis dans Atlas (CH-017, SF-25) ;
- intégrations des utilisateurs, vague C, de juillet à septembre 2027 (CH-018) : HubSpot, Google Sheets, Slack, Teams, Notion, applications Zapier et Make (CH-016, SF-20 à SF-24) ;
- statistique d'acquéreurs entre agences (refusée au lancement, à proposer en option avec l'accord des agences).
- parrainage et affiliation, phase 2 : espace partenaire et validation automatique, vers les mois 4 à 6 (SF-14, proposé ; la phase 1 est visée pour J4).

## 3. Suivi

- Rythme de revue de cette roadmap : [à compléter] (proposition : un point par semaine jusqu'au lancement, puis un par mois).
- Un jalon atteint ou décalé est noté ici avec la date, et la raison dans le registre des changements (`03_registre_changements.md`).
