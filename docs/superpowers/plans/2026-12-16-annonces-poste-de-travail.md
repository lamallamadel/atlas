# Annonces, poste de travail — Implementation Plan

**Goal:** Refaire la liste, la saisie, la vérification et la fiche des annonces selon les maquettes validées, et corriger le score de fraude des locations.

**Architecture:** Le brain garde les règles (fraude, doublon, rédaction) ; le backend les expose pendant la saisie sans rien enregistrer (`listing/ListingAssistController`) et prépare les chiffres d'une page de la liste en une requête (`listing/ListingWorkService`). Une annonce « à vérifier » porte une colonne tenue par l'entité. Les panneaux Angular existants (photos, acheteurs, publication, signalements) sont réutilisés dans la fiche à onglets.

**Spec:** maquettes validées le 16 décembre 2026 (canevas « Atlas, poste de travail du dossier »), liste avec aperçu par défaut et vue cartes au choix de l'utilisateur.

## Tâches

1. **Score de fraude des locations** — brain `fraud/`, `FraudRequest` (opération à part, catégorie en français), V205 (efface les scores faux). Tests brain et `ListingChecksBackendE2ETest`.
2. **Vérifications et texte proposé pendant la saisie** — brain `POST /api/vision/description`, routes `POST /api/v1/annonces/assist/checks` et `/assist/description`. Rien n'est enregistré.
3. **À vérifier** — colonne `annonce.to_check`, filtre `toCheck` de la liste, validation d'un signal non bloquant par un manager.
4. **Travail sur une page d'annonces** — `GET /api/v1/annonces/work`, `GET /api/v1/annonces/{id}/activity`.
5. **Écrans** — liste avec aperçu ou cartes (choix retenu), « À vérifier », « Nouvelle annonce » sur une page, fiche en quatre onglets.
6. **Parcours 04 et 24, documentation, vérification complète.**

## Review Focus

1. Un loyer normal n'est jamais jugé frauduleux, une vente au même prix au m² l'est toujours.
2. Un agent limité à « ses dossiers » ne voit ni acheteurs ni visites des autres dans la liste.
3. Le texte proposé ne remplace jamais ce que l'agent a écrit sans son accord.
4. Brain arrêté : la saisie et l'enregistrement marchent, les vérifications se disent indisponibles.
5. Une annonce validée par un manager sort de « À vérifier », et y revient si un autre signal apparaît.
