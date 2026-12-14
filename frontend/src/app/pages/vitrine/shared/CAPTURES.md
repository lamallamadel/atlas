# Captures du produit pour la vitrine

Les fichiers vont dans `src/assets/vitrine/captures/` (dossier à créer avec la première capture).

Les captures montrées sur `/biz`, `/biz/agences` et `/biz/promoteurs` sont décrites dans
`src/app/pages/vitrine/shared/captures.ts`. Tant qu'une capture a `ready: false`, elle n'apparaît
pas en production (en développement, un cadre « Capture à venir » montre sa place).

## Règles

- Captures de la vraie application, jamais de maquette retouchée qui montrerait une fonction absente.
- Données d'exemple ou de démo uniquement : aucun nom, téléphone, e-mail ni adresse d'une vraie personne.
- Une idée par capture, recadrée sur la zone utile, format 16:10, 1600 × 1000 px environ, en WebP.
- Mode clair, navigateur sans barre d'adresse ni extensions visibles.

## Écrans à capturer

| Fichier | Écran | Où |
|---|---|---|
| `pipeline.webp` | Dossiers en vue kanban, une colonne par étape | `/pro/dossiers`, bouton de vue kanban |
| `dossier-whatsapp.webp` | Un dossier client avec des messages WhatsApp dans le fil | `/pro/dossiers/<id>` |
| `bourse-aux-mandats.webp` | Bourse aux mandats : demandes et propositions | `/pro/mandats` |
| `agenda.webp` | Agenda avec des visites et des rappels | `/pro/calendar` |
| `tableau-de-bord.webp` | Tableau de bord de l'agence | `/pro/dashboard` |
| `programme.webp` | Page publique d'un programme neuf (visite 3D, lots, simulateur) | `/programmes`, puis un programme |

## Publier une capture

1. Déposer le fichier dans `src/assets/vitrine/captures/`, avec le nom du tableau.
2. Dans `captures.ts`, passer `ready` à `true` pour cette capture.
3. Vérifier la page en local (`npm start`), puis ouvrir une demande de fusion.
