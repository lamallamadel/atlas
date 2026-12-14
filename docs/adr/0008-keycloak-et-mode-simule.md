# ADR 0008 : Authentification par Keycloak, avec un mode simulé

## Status
Accepté (rétroactif). Décision prise pendant le développement, constatée dans le code et écrite le 2026-12-14 (vague 2 de la documentation).

## Contexte
Atlas a besoin de comptes pour plusieurs types d'utilisateurs (membres d'agence, propriétaires, équipe Atlas), de rôles et d'un rattachement à une agence. Écrire l'authentification soi-même est risqué ; la démonstration et le développement doivent aussi tourner sans serveur d'identité.

## Décision
- **Keycloak** (24, dans `infra/docker-compose.yml`) gère les comptes et émet des jetons OAuth2/OIDC. Le backend est un serveur de ressources : il vérifie le jeton (`issuer-uri`) et lit les rôles et le claim `org_id`.
- **Mode simulé** : quand l'émetteur est vide ou vaut `mock` et que `atlas.security.mock-auth-enabled=true`, le backend accepte des jetons fictifs (`mock-…`) qui portent rôle et agence. Les profils de développement, de test et de démonstration l'activent.
- Un jeton sans `org_id` est refusé (403 `ORG_CLAIM_MISSING`), sauf pour `SUPER_ADMIN` (PR #123, #126).

## Conséquences
- Pas de code d'authentification maison ; mots de passe, réinitialisation et double facteur relèvent de Keycloak.
- Le mode simulé permet à quiconque de choisir son rôle : il ne doit jamais être actif quand de vraies agences utilisent l'environnement unique. C'est un risque tant que démonstration et production sont confondues.
- Chaque compte Keycloak d'agence doit porter l'attribut `orgId` et le client un mapper `org_id`.

## Références
`config/SecurityConfig.java`, `config/HibernateFilterInterceptor.java`, `03_architecture/08_securite_multi_agence.md`
