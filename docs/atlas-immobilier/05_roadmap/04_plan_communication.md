# Plan de communication du projet

> **Type** : TO-BE  
> **Statut** : Proposé : rythmes et canaux à valider  
> **Source de vérité** : Oui, pour qui est informé de quoi, comment et quand  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14  
> **Dépendances** :  
- `01_roadmap_jalons.md`, `03_registre_changements.md`  
- `docs/ops/runbook.md` (communication pendant un incident)

Ce plan dit qui doit savoir quoi sur l'avancement du projet et de la plateforme, par quel canal et à quel rythme. Les coordonnées des personnes ne sont pas dans le dépôt.

## 1. Parties prenantes

| Partie prenante | Ce qu'elle attend | Influence |
|---|---|---|
| Adel, fondateur | Avancement, risques, décisions à prendre | Décide de tout |
| Agences pilotes (J3) puis clientes | Nouveautés, interruptions de service, changements de prix ou de conditions | Forte : leur usage décide de la suite |
| Propriétaires et visiteurs du portail | Disponibilité, respect de leurs données | Indirecte |
| Avocat et juriste (à trouver) | Documents à relire, délais | Bloquent la signature en ligne et la conformité |
| Comptable (à trouver) | Facturation, TVA, encaissements | Moyenne |
| Prestataires (Meta, Twilio, Stripe, hébergeur) | Respect de leurs règles d'usage | Peuvent couper un service |

## 2. Communications prévues

| Quoi | Pour qui | Canal | Rythme | Source |
|---|---|---|---|---|
| Point d'avancement : jalons, risques, décisions attendues | Adel | Point écrit | [à compléter] (proposition : chaque semaine jusqu'au lancement) | Roadmap, registre des risques |
| Nouveautés de la plateforme | Agences | Page Nouveautés de la vitrine, e-mail | À chaque version visible | `CHANGELOG.md` |
| Maintenance prévue | Agences | E-mail, bandeau dans l'application | 48 heures avant | Runbook |
| Incident en cours et fin d'incident | Agences touchées | E-mail, bandeau | Au début, puis à la résolution | Runbook, fiche d'incident |
| Fuite de données | CNDP, personnes touchées | Selon la procédure à écrire avec le juriste | Dans le délai légal | `04_qa_prod/05_securite_conformite.md` |
| Changement de prix ou de conditions | Agences | E-mail | Avant l'entrée en vigueur, délai [à compléter] | Conditions d'abonnement |
| Retours des agences pilotes | Adel | Entretien | Une fois par semaine pendant le pilote (proposé) | Avis à 30 jours dans l'application |

## 3. Règles

- Une information qui demande une action à une agence dit quoi faire et avant quand.
- Un incident est annoncé même s'il est déjà résolu quand on le découvre, s'il a touché des données.
