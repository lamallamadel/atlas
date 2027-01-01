# ADR 0007 — Migrations Flyway en production

- Statut : **accepté** le 2026-12-14 : option C, migrations lancées à la main (décision d'Adel)
- Date : 2026-12-08 (proposé), 2026-12-14 (accepté)
- Origine : point ouvert du lot de tests T3

## Décision (2026-12-14)

**Option C : les migrations de production se lancent à la main**, avant le déploiement du backend
qui en a besoin, avec `infra/scripts/migrate-postgres.sh` :

1. `infra/scripts/migrate-postgres.sh info` : état de chaque migration (lecture seule).
2. `infra/scripts/migrate-postgres.sh migrate` : montre l'état, demande de taper `OUI`, sauvegarde la
   base (`backup-postgres.sh avant-migration`), applique les migrations en attente, remontre l'état.
3. Le déploiement GitHub (`ci-cd.yml`, job `backend-deploy`) lance `migrate-postgres.sh check` juste
   après le `git pull` : s'il reste une migration en attente ou en échec, il s'arrête **avant** de
   reconstruire et de redémarrer le backend. L'ancienne version reste en service ; on lance la
   migration, puis on relance le déploiement.

**Note du 2026-12-26 (ADR 0015, lot 1).** Le script joue désormais aussi `db/migration-postgres` par
défaut : sans lui, il manquait 12 index et les 2 déclencheurs qui figent les factures émises (V212),
et Flyway refusait de les rattraper ensuite. Une base déjà migrée sans ce dossier demande un passage
unique avec `-outOfOrder=true`, après sauvegarde et répétition sur une copie.

**Note du 2027-01-01 (SF-03, lot 9) : migration qui réécrit des données, et son script de retour.**
V273 ne crée ni table ni colonne : elle reprend les mandats de location en cours à une étape retirée
(`dossier.status_code`) et écrit une ligne d'historique par dossier, signée `reprise-parcours`. Comme
toute migration, elle se lance à la main avant le déploiement (`migrate-postgres.sh migrate`, qui
sauvegarde d'abord). À lancer juste avant : entre la migration et le redémarrage, l'ancienne version
affiche le code des nouvelles étapes au lieu de leur libellé et ne propose aucun passage depuis elles.

Une migration de ce genre vient avec un script de retour, rangé dans `db/retour/` sous le même numéro
(`U273__Rent_mandate_journey.sql`). Flyway ne lit pas ce dossier : ni l'application ni
`migrate-postgres.sh` ne le jouent. Pour revenir à la version précédente du backend, le passer à la
main avant de la redéployer, après une sauvegarde :
`docker exec -i postgres_db psql -U <utilisateur> -d <base> < backend/src/main/resources/db/retour/U273__Rent_mandate_journey.sql`.
Il rend son ancienne étape à chaque dossier qui n'a pas bougé depuis la reprise, retire les lignes
d'historique défaites, et finit par une requête de contrôle : les dossiers qu'elle liste ont avancé
dans le nouveau parcours et se traitent à la main. La ligne V273 reste dans l'historique de Flyway ;
la remettre en attente demande un `flyway repair` réfléchi, pas pendant un déploiement. Le test
`RentMandateJourneyMigrationTest` joue l'aller et le retour sur une base remplie.

À l'origine, le script jouait les mêmes dossiers et le même réglage que `application.yml` (`db/migration`,
`json_type=JSONB`, `baseline-on-migrate`). Avant la première utilisation, la vérification en lecture
seule décrite plus bas (`flyway_prod_check.py`) reste à faire : elle dit si l'historique de la base
de production est propre.

**Constat en relisant le code (déduit, non vérifié sur le serveur).** Avec Spring Boot 4, la
configuration automatique de Flyway est dans le module `spring-boot-flyway`, que le jar n'embarque
pas (seulement en test, voir `E2eFlywayConfig`). Les réglages `spring.flyway.*` sont donc sans effet
en production : le backend ne migre déjà plus la base à son démarrage, et le point 1 du contexte
ci-dessous ne vaut plus depuis ce passage. Rien n'est à couper dans le code ; en revanche, les
migrations ajoutées depuis n'ont peut-être jamais été jouées sur le serveur. `migrate-postgres.sh info`
le dira. Le garde-fou `ddl-auto: validate` empêche toujours le démarrage sur un schéma qui ne
correspond pas aux entités.

## Contexte : ce que fait le dépôt aujourd'hui (au 2026-12-08)

1. **Le déploiement** (`.github/workflows/ci-cd.yml`, job `backend-deploy`) fait sur le serveur : `git pull`,
   `docker compose build backend`, `docker compose up -d backend`, puis attend 2 minutes l'état *healthy*.
   Aucune sauvegarde de la base avant, aucune étape de migration à part : Flyway tourne **au démarrage de
   l'application**, dans le conteneur.
2. **Le profil actif en production** vient de `infra/docker-compose.yml` :
   `SPRING_PROFILES_ACTIVE: ${SPRING_PROFILES_ACTIVE:-elk}`. Si le `.env` du serveur ne le fixe pas,
   seul `elk` est actif, et `application-elk.yml` ne dit rien de Flyway. C'est alors `application.yml`
   qui s'applique :
   - `locations: classpath:db/migration` seulement : **les migrations PostgreSQL** (`db/migration-postgres`,
     V100–V106, V122, V143, V144 : index plein texte, index partiels de l'outbox et des consentements,
     référentiels par agence) **ne sont jamais jouées** ;
   - `baseline-on-migrate: true` avec la version de base par défaut (1).
   Avec le profil `prod`, les deux dossiers sont chargés et la version de base est 0.
3. **Numérotation** : les migrations PostgreSQL portent des numéros (V100–V144) plus bas que la dernière
   migration commune (V183). Sur une base où V183 est déjà passée, Flyway **refuse de démarrer**
   (« resolved migration not applied ») tant que `out-of-order` n'est pas activé. Passer de `elk` à `prod`
   sans précaution bloquerait donc le démarrage.
4. **`baseline-on-migrate: true`** : face à une base non vide sans table `flyway_schema_history`, Flyway
   pose une ligne de base et joue ensuite toutes les migrations au-dessus, sur un schéma qui existe déjà.
   Résultat au mieux un échec au démarrage, au pire un schéma à moitié modifié.
5. **Garde-fou existant** : `ddl-auto: validate` partout hors dev — l'application ne démarre pas sur un
   schéma qui ne correspond pas aux entités. Elle ne corrige rien.
6. `CLAUDE.md` signale que la base de production « peut avoir des migrations appliquées hors du dépôt » :
   la validation Flyway échoue alors au démarrage (« applied migration not resolved locally »).

On ne sait pas, depuis le dépôt, lequel de ces cas est vrai en production. **Première étape, sans
risque** : lire l'historique et le comparer au dépôt.

```bash
# Sur le serveur (lecture seule)
docker exec -i <conteneur_postgres> psql -U atlas -d atlas -At -F, \
  -c "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank" > historique.csv
docker exec backend_app printenv SPRING_PROFILES_ACTIVE
# Dans le dépôt
python3 scripts/db/flyway_prod_check.py historique.csv
```

Le script liste les migrations en échec, celles appliquées mais absentes du dépôt, celles plus basses
que la dernière appliquée (refusées sans `out-of-order`) et celles en attente ; code retour 1 s'il y a
un blocage.

## Options

| | A. Migration au démarrage, configuration corrigée | B. Étape de migration séparée dans le déploiement | C. Migrations à la main |
|---|---|---|---|
| Principe | On garde Flyway au démarrage ; profil `prod` explicite, `baseline-on-migrate: false`, sauvegarde `pg_dump` avant chaque déploiement | Le déploiement sauvegarde, lance `flyway migrate` (conteneur Flyway ou l'application en mode migration seule), puis démarre la nouvelle version, qui ne fait que valider | Adel lance les migrations avant chaque déploiement |
| Effort | Faible | Moyen | Nul au départ |
| Migration longue | Peut dépasser les 2 minutes du contrôle de santé | Hors du délai de démarrage | Maîtrisée |
| Échec | L'ancienne version est déjà arrêtée | L'ancienne version tourne encore | Selon la discipline |
| Risque d'oubli | Aucun | Aucun | Élevé |

## Recommandation (2026-12-08, non retenue)

**A tout de suite, B ensuite**, une fois l'état réel connu :

1. Lancer la vérification ci-dessus et me transmettre la sortie du script (aucun secret dedans).
2. Selon le résultat :
   - historique propre, profil `elk` seul → jouer **une fois**, à la main et après sauvegarde, les
     migrations PostgreSQL manquantes avec `out-of-order` activé ponctuellement ; puis profil
     `prod,elk` fixé dans le `.env` du serveur ;
   - migrations appliquées hors dépôt → les rapatrier dans le dépôt (ou les déclarer ignorées par motif
     précis) avant tout changement ;
   - échec dans l'historique → réparer d'abord (`flyway repair` après examen), jamais pendant un déploiement.
3. Dans le dépôt (lot suivant, une fois le point 2 fait) : `baseline-on-migrate: false` en `prod` et
   `staging` ; `pg_dump` horodaté avant `docker compose up` dans `ci-cd.yml` ; règle pour les nouvelles
   migrations PostgreSQL : numéro **au-dessus** de la dernière migration commune (plus de numéros bas).
4. Plus tard (B) : étape `migrate` séparée avant le redémarrage, pour qu'un échec laisse l'ancienne
   version en service.

## Ce qui n'est pas fait ici

Ni `out-of-order`, ni changement de profil, ni réparation de l'historique : cela dépend de l'état
réel de la base, que seul le serveur montre. Activer `out-of-order` ou changer de profil à
l'aveugle peut bloquer le démarrage ou jouer des migrations sur un schéma inattendu.
