# Console plateforme, lot 2 — Implementation Plan

**Goal:** Créer une agence complète, recevoir de vraies demandes d'ouverture, réunir une agence sur une fiche et encadrer l'accès du support.

**Architecture:** Tout vit dans le package `platform/` du lot 1. `AgencyAdminDirectory` isole Keycloak (implémentation réelle, et une simulée en mode mock). `SupportAccessGuard` est un intercepteur placé juste après `HibernateFilterInterceptor`. Côté Angular, l'accès support est gardé dans l'onglet (`SupportAccessStore`) et `HttpAuthInterceptor` envoie l'organisation visée.

**Spec:** `docs/atlas-immobilier/02_fonctionnel/specs/SF-26_console_plateforme.md` § 9 bis. Contraintes du lot 1 reconduites.

## Tâches

1. **Création d'agence** — `AgencyCreationService`, `AgencyAdminDirectory`, `PlatformAgencyController`. Tests `AgencyCreationBackendE2ETest` : tout est créé ; annuaire en panne → rien ne reste ; base en échec → compte supprimé ; e-mail non parti → agence créée, renvoi possible ; validations.
2. **Demandes** — `AgencyRequest*`. Tests `AgencyRequestBackendE2ETest` : demande publique, doublon silencieux, acceptation par la création, double décision, refus, droits ; formulaire public limité en débit.
3. **Fiche agence** — `PlatformAgencyService.sheet`. Tests : réunit les sources, 404 pour un propriétaire ou une inconnue, `SUPER_ADMIN` seulement.
4. **Accès support** — `SupportAccess*`, `SupportAccessGuard`, `ReportingController.orgOf` sans exception. Tests `SupportAccessBackendE2ETest` : refus sans accès, lecture avec, écriture refusée, expiration, une autre agence, fermeture, journal, balayage de toutes les routes de lecture.
5. **Écrans plateforme** — demandes, création, fiche. Tests Vitest.
6. **Accès support à l'écran et `/signup`** — intercepteurs, bandeau, boutons d'écriture, formulaire. Tests Vitest.
7. **Parcours 20, documentation, vérification complète.**

## Review Focus

1. Compte Keycloak orphelin quand la base refuse après sa création.
2. Accès expiré pendant la consultation : la requête suivante est refusée et l'écran sort de l'agence.
3. `/api/v1/admin/organization/settings` lit l'agence de l'en-tête malgré son préfixe `/admin/`.
4. Deux acceptations simultanées de la même demande.
5. Nom d'agence sans lettre latine (arabe) : l'identifiant reste valide.
