# Runbook d'exploitation

- Type : procédure d'exploitation
- Statut : en vigueur ; remplace `docs/archive/03_technique/17_runbook_dev_deploy_mvp.md` (archivé)
- Source de vérité : `infra/docker-compose.yml`, `infra/scripts/`, `.github/workflows/ci-cd.yml`
- Responsable de garde : [à compléter]
- Dernière vérification : 2026-12-14

Toutes les commandes se lancent **sur le serveur**, depuis `/opt/atlas` (dépôt) ou `/opt/atlas/infra`
(`docker compose`). Deux environnements depuis le 2026-12-20 (préprod et production, voir `deploiement.md`) : vérifier sur quel serveur on est avant chaque commande.

## Objectifs de service

| Objectif | Valeur |
|---|---|
| Délai maximal de remise en service après une panne | [à compléter] |
| Perte de données acceptable (depuis la dernière sauvegarde) | [à compléter] ; aujourd'hui jusqu'à 24 heures avec une sauvegarde quotidienne |
| Heures de support | [à compléter] |

## État du service en une minute

```bash
cd /opt/atlas/infra
docker compose ps                                   # tous « running », « healthy » quand un contrôle existe
curl -fsS http://127.0.0.1:8080/actuator/health     # backend : {"status":"UP"}
docker logs backend_app --since 15m | grep -E "ERROR|WARN" | tail -50
df -h /  /var/lib/docker                            # disque
free -h                                              # mémoire (le brain peut prendre 4 Go)
```

Tableaux de bord et alertes : [supervision.md](supervision.md).

## Incidents courants

| Symptôme | Vérifier | Action |
|---|---|---|
| Le site ne répond pas | `docker compose ps nginx backend` ; Cloudflare | `docker compose up -d nginx backend` ; si le backend redémarre en boucle, lire `docker logs backend_app --tail 200` |
| Le backend ne démarre pas : `Schema-validation` | Une migration n'a pas été jouée | `infra/scripts/migrate-postgres.sh info`, puis `migrate` ([déploiement](deploiement.md)) |
| Déploiement arrêté : « Migrations en attente » | Normal : ADR 0007 | Lancer la migration, puis relancer le job |
| « Accès refusé » partout après connexion | Jeton sans agence (`ORG_CLAIM_MISSING` dans les journaux) | Se déconnecter puis se reconnecter ; en Keycloak, attribut `orgId` du compte et mapper `org_id` |
| 403 `FEATURE_DISABLED` | Module coupé pour l'agence | Super-admin : activer le module dans l'administration de l'agence |
| WhatsApp n'envoie plus | Grafana « Outbound messaging » ; quota Meta ; modèles approuvés | Voir `docs/whatsapp-test-setup.md` |
| Suggestions et scores absents | `docker compose ps brain` ; `docker logs brain_app` | Le backend fonctionne sans le brain ; `docker compose restart brain` (chargement de plusieurs minutes) |
| Disque plein | `docker system df` ; `/var/backups/atlas` ; journaux Elasticsearch | Supprimer les images inutiles (`docker image prune`), réduire la rétention des journaux ; ne jamais supprimer un volume de données |

Après chaque incident qui a touché des agences : une fiche avec le gabarit
`docs/atlas-immobilier/_gabarits/fiche_incident.md`, rangée dans `docs/ops/incidents/`.

## Opérations planifiées

| Opération | Quand | Comment |
|---|---|---|
| Sauvegarde de la base | Chaque jour (cron) et avant chaque migration | [sauvegardes-postgres.md](sauvegardes-postgres.md) |
| Sauvegarde des photos et documents | Chaque jour (cron), après la base | [sauvegardes-postgres.md](sauvegardes-postgres.md) |
| Test de restauration | Chaque mois | `infra/scripts/restore-test-postgres.sh` et `infra/scripts/restore-files.sh` |
| Mise à jour du système et de Docker | [à compléter] | Hors des heures d'usage des agences |
| Renouvellement des certificats | Géré par Cloudflare | — |
| Revue des accès (Keycloak, serveur, GitHub) | [à compléter] | — |

## Redémarrer ou arrêter

```bash
cd /opt/atlas/infra
docker compose restart backend         # un service
docker compose up -d                   # tout ce qui doit tourner
docker compose down                    # tout arrêter (les volumes de données restent)
```

Ne jamais lancer `docker compose down -v` : l'option `-v` supprime les volumes, donc la base.

## Restaurer après une perte de données

Suivre « Restaurer pour de vrai » dans [sauvegardes-postgres.md](sauvegardes-postgres.md). Prévenir
les agences touchées avant (fenêtre de coupure) et après (données perdues depuis la sauvegarde).
