# Gabarits de documentation

Modèles à copier pour tout nouveau document de `docs/`. Chaque document commence par l’en-tête standard (`00_en-tete.md`).

| Gabarit | Pour quoi | Où le ranger |
|---|---|---|
| `00_en-tete.md` | En-tête commun à tous les documents | En tête de chaque fichier |
| `spec_fonctionnelle.md` | Spécification d’un domaine ou d’un cas d’usage (modèle : spec 13) | `02_fonctionnel/` |
| `adr.md` | Décision d’architecture | `docs/adr/NNNN-titre-court.md` |
| `fiche_incident.md` | Compte rendu d’incident de production | `docs/ops/incidents/AAAA-MM-JJ-titre.md` |

Les documents de pilotage (charte, hypothèses et contraintes, journal des décisions, registre des risques) ne sont pas dans le dépôt, qui est public : ils sont tenus en privé par l’équipe projet. Une décision technique y est référencée par le numéro de son ADR.

## Identifiants

| Préfixe | Objet | Exemple |
|---|---|---|
| `EX-<domaine>-NNN` | Exigence fonctionnelle | `EX-MANDAT-012` |
| `CA-<domaine>-NNN` | Critère d’acceptation | `CA-MANDAT-012-1` |
| `R-<DOMAINE>-NN` | Règle métier (existant : `R-PROP-01`) | `R-PROP-07` |
| `UC-<lettre>N` | Cas d’usage | `UC-P5` |
| `ADR NNNN` | Décision d’architecture | `ADR 0007` |
