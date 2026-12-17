# Bourse aux mandats, poste de travail — Implementation Plan

**Goal:** Refaire la bourse aux mandats côté agence selon les maquettes : liste à gauche, demande au centre, réponse à droite, sans changer de page.

**Architecture:** `MarketplaceComponent` tient les quatre listes et la sélection ; l'adresse est la source de vérité (`/pro/mandats?onglet=…&demande|proposition|mandat=…`). Quatre panneaux : demande, réponse (formulaire), proposition, échanges, mandat (remplace la fenêtre). Les anciennes adresses (`/mandats/demandes/:id`, `/mandats/propositions/:id`, envoyées par les alertes) redirigent. Côté backend, seulement des champs en plus dans les vues ; aucune migration, aucune route nouvelle.

**Spec:** maquettes « Bourse » du canevas « Atlas, poste de travail du dossier » (16 décembre 2026), SF-06.

## Tâches

1. **Vues** — `AgencyRequest.answerBefore`, `.declined` ; `AgencyProposal.propertyType|surface|rooms|expectedPrice|statusAt` ; `Mandate.annonceStatus`. Tests `MandateMarketplaceBackendE2ETest`.
2. **Écran** — liste et sélection par l'adresse, quatre onglets, téléphone : la liste puis le détail.
3. **Panneaux** — demande, réponse, proposition, échanges, mandat (signature, offres, fin).
4. **Parcours 06 étendu, documentation, vérification complète.**

## Review Focus

1. Sur téléphone, ouvrir la liste ne marque aucun message comme lu.
2. Un collègue qui ouvre une demande déjà traitée par un autre agent comprend pourquoi il ne voit pas les échanges.
3. Un texte commencé n'est pas perdu quand on regarde une autre demande.
4. Une demande directe déclinée ne reste pas « à répondre ».
5. Retirer une proposition est définitif : l'écran le dit avant.
