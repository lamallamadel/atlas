# Supervision

- Type : procédure d'exploitation
- Statut : en vigueur ; complète `docs/observability/README.md` (détail des métriques WhatsApp)
- Source de vérité : `infra/prometheus/`, `infra/grafana/`, `infra/elk/`, `infra/docker-compose.yml`
- Responsable : [à compléter]
- Dernière vérification : 2026-12-14

## Ce qui est en place

| Outil | Adresse sur le serveur | Ce qu'il montre |
|---|---|---|
| Prometheus | `127.0.0.1:9090` | Métriques du backend (`/actuator/prometheus`), toutes les 10 secondes |
| Grafana | `127.0.0.1:3000` | Tableaux « Atlas Backend Overview », « Atlas Business KPIs », « Outbound Messaging Production Observability » |
| Kibana (Elasticsearch, Logstash, Filebeat) | `127.0.0.1:5601` | Journaux des conteneurs |
| Contrôles de santé Docker | `docker compose ps` | PostgreSQL, Redis, Keycloak, brain, backend, Elasticsearch, ml-service |

Ces adresses ne sont ouvertes que sur le serveur. Pour les consulter depuis un poste :
`ssh -L 3000:127.0.0.1:3000 <utilisateur>@<serveur>`, puis `http://localhost:3000`.

## Alertes

`infra/prometheus/alerts.yml` définit 15 alertes :

- **Messagerie sortante** (12) : file d'attente trop longue, messages en échec définitif, taux de
  réussite bas, latence, quota WhatsApp proche ou dépassé, messages bloqués, pics d'échec par canal,
  trop de reprises.
- **Santé du système** (3) : backend injoignable (`ServiceDown`), mémoire, processeur.

**Limite importante : ces alertes ne préviennent personne.** Aucun Alertmanager n'est branché
(`prometheus.yml`, ligne commentée). Elles ne se voient que dans Prometheus et Grafana.

## À décider

| Question | Proposition |
|---|---|
| Qui est prévenu, et comment ? | [à compléter] : par exemple un e-mail ou un message WhatsApp à la personne de garde |
| Surveillance de l'extérieur (le serveur entier tombé ne peut pas alerter lui-même) | Un service de vérification externe qui appelle `/actuator/health` toutes les minutes |
| Garder ELK en production ? (mémoire du serveur unique) | Décision ouverte au journal du pilotage |
| Erreurs du frontend et du backend (Sentry) | Désactivé par défaut (`sentry.enabled`) ; à activer si un compte est ouvert |

## Vérifications régulières

- Chaque jour : `docker compose ps`, tableau « Atlas Backend Overview » (erreurs 5xx, temps de réponse).
- Chaque semaine : espace disque, taille des sauvegardes, alertes déclenchées dans Prometheus.
- Après chaque déploiement : contrôle de santé du backend (fait par le job), puis un parcours de
  connexion et d'ouverture d'un dossier.
