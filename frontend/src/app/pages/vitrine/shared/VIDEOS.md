# Vidéos du produit pour la vitrine

Quatre vidéos sont prévues (vague 2 du plan « 5 CRM »). Aucune n'est tournée : leurs emplacements
sont prêts et restent cachés en production tant que `ready` vaut `false` dans `videos.ts`.

| Fichier | Vidéo | Durée | Où elle apparaît |
|---|---|---|---|
| `presentation-fr.mp4` | Présentation en français | 3 min | `/biz` |
| `presentation-darija.mp4` | La même présentation en darija, sous-titrée en français | 3 min | `/biz` |
| `demo-agence.mp4` | Démo enregistrée « une journée d'agence » | 8 min | `/biz/agences`, `/biz/pour/directeur-agence` |
| `demo-promoteur.mp4` | Démo enregistrée « un programme neuf » | 6 min | `/biz/promoteurs` |

## Règles

- Tournage sur la vraie application, avec les **données d'exemple** créées à l'ouverture d'un espace
  ou le compte de démonstration : aucun nom, téléphone, e-mail ni conversation d'une vraie personne.
- Ne montrer que ce que l'application fait : la diffusion Mubawab / Avito est un **flux** que le
  portail lit, l'agenda s'**exporte** (abonnement iCal), l'import se fait pour les **leads** en CSV
  (pas d'import d'annonces). Ni chiffres de clients, ni témoignages, ni logos.
- Voix : « l'équipe Atlas Immobilier ». Pas de prix dans les vidéos (ils changent, la page Tarifs
  fait foi).
- Sous-titres français obligatoires (WebVTT), pour le son coupé et l'accessibilité.
- Format : MP4 H.264, 1920 × 1080, 30 i/s, moins de 40 Mo pour 3 minutes ; image d'aperçu WebP
  1600 × 900 tirée de la vidéo.
- Servies depuis `src/assets/vitrine/videos/` : pas de YouTube ni Vimeo intégrés, donc pas de
  cookie ni de transfert de données vers une plateforme vidéo.

## Publier une vidéo

1. Déposer dans `src/assets/vitrine/videos/` la vidéo, son aperçu et ses sous-titres, avec les noms
   du tableau (`presentation-fr.mp4`, `presentation-fr.webp`, `presentation-fr.vtt`…).
2. Dans `videos.ts`, passer `ready` à `true` pour cette vidéo.
3. Reconstruire et redéployer le frontend.

## 1. Présentation en français (3 min)

Fil rouge : un client écrit pour un appartement, l'agence ne le perd pas.

| Temps | À l'écran | Voix off |
|---|---|---|
| 0:00 à 0:15 | Titre « Atlas Immobilier », puis le portail avec une annonce | « Un client vous écrit pour un appartement. Combien de ces demandes se perdent entre WhatsApp, les carnets et les tableurs ? » |
| 0:15 à 0:40 | Arrivée du contact : le dossier se crée, attribué à un agent (tour de rôle) | « Avec Atlas Immobilier, chaque demande devient un dossier, attribué à un agent selon vos règles : file partagée, agent de l'annonce ou tour de rôle. » |
| 0:40 à 1:10 | Le dossier : fil d'activité, messages WhatsApp, étape du dossier | « L'agent répond sur WhatsApp depuis le dossier. Toute l'équipe voit l'historique, même si l'agent change. » |
| 1:10 à 1:35 | Page Relances et visites, puis une visite réservée en ligne dans l'agenda | « Relances et visites montre qui attend une réponse. Les clients réservent une visite en ligne, et elle s'exporte vers votre agenda. » |
| 1:35 à 2:05 | Bourse aux mandats : une demande de propriétaire, la proposition de l'agence | « La bourse aux mandats vous montre les propriétaires de votre ville qui cherchent une agence vérifiée. Vous leur faites votre proposition. » |
| 2:05 à 2:30 | Paramètres → Intégrations, carte Mubawab : création de l'adresse du flux | « Vos annonces partent sur le portail Atlas Immobilier, avec un flux pour Mubawab et Avito selon votre accord avec eux. » |
| 2:30 à 2:50 | Tableau de bord, rapport gagnés / perdus | « Le directeur voit ce qui marche : tableau de bord, rapports par e-mail, dossiers gagnés et perdus. » |
| 2:50 à 3:00 | Écran de fin : « Demander une démo » et l'adresse de la vitrine | « Toutes les fonctions sont dans chaque offre. Demandez votre démo sur la vitrine. » |

## 2. Présentation en darija (3 min)

Même découpage et mêmes écrans que la version française, voix off en darija par une personne qui
la parle au quotidien, relue avant le montage. Sous-titres en français. Garder les mots de
l'application tels qu'ils s'affichent (« Dossiers », « Relances et visites », « Bourse aux
mandats ») pour que l'agent les retrouve.

## 3. Démo enregistrée « une journée d'agence » (8 min)

1. Connexion comme manager, tableau de bord (30 s).
2. Paramètres → Équipe : rôles, « chaque agent ne voit que ses dossiers », règle de distribution (1 min).
3. Un nouveau lead arrive et va à un agent ; l'agent le qualifie et écrit sur WhatsApp (1 min 30).
4. Passage d'étape demandé par l'agent, validé par le manager dans Passages à valider (1 min).
5. Relances et visites, visite réservée, abonnement de l'agenda (1 min).
6. Bourse aux mandats : répondre à une demande de propriétaire (1 min 30).
7. Rapports : gagnés / perdus, parcours des dossiers, rapports par e-mail (1 min).
8. Export des données de l'agence par l'administrateur (30 s).

## 4. Démo enregistrée « un programme neuf » (6 min)

1. Créer un programme et ses lots : type, surface, étage, prix (1 min 30).
2. Ajouter la visite 3D du programme (30 s).
3. Page publique du programme : visite 3D, lots disponibles, simulateur de crédit (1 min 30).
4. Réservation en ligne d'un lot par un acheteur : lot bloqué 7 jours, dossier créé, alerte (1 min).
5. Confirmer la vente, puis statistiques du programme (1 min 30).

## Décision ouverte

Qui tourne et dans quel ordre : français d'abord puis darija, ou les deux d'emblée (voir le plan
« Vitrine Atlas Immobilier : leçons de 5 CRM et plan d'amélioration », décisions à prendre).
