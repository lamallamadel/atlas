# <Domaine ou cas d’usage> — <phrase qui dit ce que l’utilisateur obtient>

> **Type** : TO-BE | AS-IS  
> **Statut** : Brouillon  
> **Source de vérité** : Oui (<périmètre>)  
> **Responsable** :  
> **Dernière vérification** : AAAA-MM-JJ, commit `…`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md` (codes)  
- `docs/atlas-immobilier/02_fonctionnel/02_regles_metier.md` (règles communes)  
- `docs/adr/…` (choix de modèle)

## 1. En bref

Trois à cinq lignes : le problème, pour qui, ce que la fonction change. État de livraison par lot.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu’il fait ici |
|---|---|---|

## 3. Périmètre

**Inclus :** …  
**Exclu :** … (et où c’est traité, le cas échéant)

## 4. Exigences et parcours

Un parcours par cas d’usage (`UC-xN`). Chaque exigence a un identifiant `EX-<domaine>-NNN`, est testable et dit « doit ».

### UC-x1 — <titre>

- **Déclencheur :**
- **Préconditions :**
- **Scénario nominal :** 1. … 2. …
- **Variantes et erreurs :** message exact affiché à l’utilisateur.
- **Exigences :** `EX-…-001` …

## 5. Règles métier

| ID | Règle | Où elle est appliquée (classe, route) |
|---|---|---|

## 6. Modèle de données

Tables et champs ajoutés ou modifiés, migration Flyway (`Vnnn__…`), cycle de vie (statuts et passages).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT | OWNER | Visiteur |
|---|---|---|---|---|---|

## 8. API

| Méthode | Route | Rôle | Réponses (codes et erreurs) |
|---|---|---|---|

## 9. Écrans

| Route Angular | Écran | Ce qu’on y fait |
|---|---|---|

## 10. Notifications

| Événement | Destinataire | Canal (WhatsApp, SMS, e-mail, in-app) | Consentement requis |
|---|---|---|---|

## 11. Conformité et sécurité

Données personnelles traitées, consentements (loi 09-08), isolation entre agences, limites anti-abus.

## 12. Critères d’acceptation

Format Étant donné / Quand / Alors, un identifiant `CA-…` par critère, rattaché à une exigence `EX-…`. Indiquer le test qui le couvre (classe JUnit, spec Vitest, parcours Playwright).

| ID | Exigence | Critère | Test |
|---|---|---|---|

## 13. Indicateurs

Ce qu’on mesure pour savoir que la fonction sert.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
