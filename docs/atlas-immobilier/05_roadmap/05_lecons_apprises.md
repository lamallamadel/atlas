# Leçons apprises

> **Type** : Référence  
> **Statut** : Validé ; à compléter à chaque jalon et après chaque incident  
> **Source de vérité** : Oui, pour les leçons et les règles qui en découlent  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14  
> **Dépendances** :  
- `04_qa_prod/01_plan_qualite_tests.md` (règles de qualité qui en découlent), `CLAUDE.md`, `docs/adr/`

Chaque leçon dit ce qui s'est passé, pourquoi, et la règle adoptée pour que cela ne revienne pas. Une leçon n'a de valeur que si sa règle est appliquée quelque part : dans un test, un script, la CI ou un document de référence.

| Id | Date | Ce qui s'est passé | Cause | Règle adoptée | Appliquée dans |
|---|---|---|---|---|---|
| LA-01 | 2026-11-23 | La documentation décrivait une plateforme différente du code (156 notes dans `frontend/docs` et `backend/docs`, specs périmées) | Notes écrites à chaque lot, jamais relues ni rangées | Un seul document AS-IS d'ensemble, en-tête avec la date et le commit de vérification, notes de travail archivées | `00_etat_avancement_mvp.md`, `_gabarits/00_en-tete.md`, vague 4 (139 notes archivées) |
| LA-02 | 2026-12-14 | Deux branches parallèles ont pris les mêmes numéros de migration (V192 à V195) | Numéro choisi à la création de la branche, sans voir les autres | Prendre le numéro de migration au moment de la fusion ; vérifier `master` juste avant | Ce document ; checklist de mise en production (migrations listées) |
| LA-03 | 2026-12-14 | Une mise à jour faite pour le compte de la plateforme ne touchait aucune ligne | Hibernate applique le filtre d'agence aussi aux mises à jour JPQL en masse | Une mise à jour qui doit toucher une autre agence s'écrit en SQL natif, avec un test E2E | `04_qa_prod/01_plan_qualite_tests.md` § 3 ; `MessageQuotaBackendE2ETest` |
| LA-04 | 2026-12-14 | Une couleur enregistrée malgré une requête refusée | Le service modifiait l'entité avant de valider la deuxième valeur | Valider toutes les valeurs reçues avant de modifier quoi que ce soit | `04_qa_prod/01_plan_qualite_tests.md` § 3 ; `AgencyBrandingBackendE2ETest` |
| LA-05 | 2026-12-14 | Les 244 specs Vitest du frontend ne tournaient jamais en CI | Le job utilisait Node 18, qu'Angular 21 refuse ; l'échec était devenu « normal » | Un job rouge sur `master` est corrigé ou retiré, pas toléré ; liste tenue des échecs connus | `04_qa_prod/01_plan_qualite_tests.md` § 5 |
| LA-06 | 2026-12-14 | Le déploiement automatique s'est lancé sans son secret et a échoué | Le secret n'avait jamais été mis en place ; rien ne le signalait avant la fusion | Prérequis de déploiement vérifiés une fois et notés dans la checklist | `04_qa_prod/04_checklist_mise_en_production.md` § 2 |
| LA-07 | 2026-12-14 | La connexion « Mock admin » en local donnait un jeton sans agence, refusé après le durcissement de la sécurité | Le mode simulé n'avait pas suivi le changement de règle | Toute règle d'accès nouvelle est testée aussi avec le mode simulé local | PR #126 ; ADR 0008 |
| LA-08 | 2026-12-14 | Une variable locale nommée `org` a empêché la compilation d'un test | Elle masquait le paquet `org.hamcrest` | Ne pas nommer une variable comme un paquet importé (`org`, `com`, `java`) | Ce document |
