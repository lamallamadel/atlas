# Sécurité et conformité

> **Type** : Référence (AS-IS pour les contrôles en place, TO-BE pour les obligations à remplir)  
> **Statut** : Validé pour les contrôles ; volet juridique à compléter avec un juriste  
> **Source de vérité** : Oui, pour la liste des obligations et des contrôles qui y répondent ; le détail technique reste dans `03_architecture/08_securite_multi_agence.md`  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `1ceacaea`  
> **Dépendances** :  
- `03_architecture/08_securite_multi_agence.md` (qui peut appeler quoi, authentification, cloisonnement, protections)  
- ADR 0003 (isolation des agences), 0008 (Keycloak), 0012 (signature électronique, loi 43-20), 0013 (WhatsApp et Twilio)  
- `03_architecture/10_modele_donnees.md` (tables de consentement et d'audit)

Ce document relie chaque obligation (loi, contrat, engagement envers les agences) aux contrôles qui y répondent dans le produit, et à la preuve qu'ils fonctionnent. Les faiblesses connues et leur traitement sont suivis dans le registre des risques, hors dépôt.

## 1. Obligations

| Id | Obligation | Origine |
|---|---|---|
| OB-01 | Ne traiter les données personnelles des prospects, propriétaires et clients qu'avec une base légale, le plus souvent leur consentement, et en garder la preuve | Loi 09-08 |
| OB-02 | Déclarer les traitements à la CNDP, ou obtenir son autorisation, avant la mise en service | Loi 09-08 |
| OB-03 | Permettre à une personne d'accéder à ses données, de les rectifier et de s'opposer à leur traitement | Loi 09-08 |
| OB-04 | Conserver les données le temps nécessaire, pas plus | Loi 09-08 |
| OB-05 | Prévenir la CNDP et les personnes touchées en cas de fuite, selon la gravité | Loi 09-08, fiche d'incident |
| OB-06 | Une signature électronique simple doit identifier le signataire, prouver son consentement et garder le document intact | Loi 43-20 (ADR 0012) |
| OB-07 | Une agence ne voit jamais les données d'une autre agence | Engagement envers les agences |
| OB-08 | N'envoyer de message WhatsApp ou SMS qu'à une personne qui l'a accepté, dans les heures permises | Loi 09-08, politique de Meta (ADR 0013) |
| OB-09 | Garder une trace des actions sensibles (publication, suspension, réattribution, modération, signature) | Engagement envers les agences, besoin de preuve |

## 2. Contrôles en place

| Obligation | Contrôle | Preuve |
|---|---|---|
| OB-01 | Consentement enregistré avec sa preuve à chaque formulaire public (`core.consent`, tables `consentement` et `consentement_event`) ; contact refusé sans consentement | `PortalLeadMultiAgencyBackendE2ETest` (CA-POR-004) |
| OB-01 | Coordonnées du propriétaire transmises à une agence seulement après son accord explicite (R-PROP-09) ; numéros masqués dans les messages avant cet accord | `MandateMarketplaceBackendE2ETest`, `ContactMaskerTest` |
| OB-03 | Export complet des données de l'agence (*Paramètres → Agence → Export des données*) | `DataExportAccessBackendE2ETest`, `DataExportContentBackendE2ETest` |
| OB-06 | Document de mandat figé et identique pour les deux parties, code envoyé au signataire, consentement exigé, document signé classé ; signature en ligne coupée tant que le modèle n'est pas validé | `MandateSignatureBackendE2ETest` (CA-MAN-001 à 004) |
| OB-07 | Filtre d'agence sur toutes les entités, y compris le chargement par identifiant ; identifiant d'agence pris dans le jeton, pas dans la requête | `TenantIsolationSweepBackendE2ETest` (CA-SEC-001) |
| OB-08 | Envoi sortant bloqué sans consentement ; files d'envoi avec reprise et limites de débit | `WhatsAppOutboundFlowBackendE2ETest`, `WhatsAppRetryAndRateLimitIntegrationTest` |
| OB-09 | Journal d'audit (`@Auditable`, table `audit_event`) | `DataInvariants`, tests de publication et de réattribution |
| Toutes | Authentification Keycloak (OIDC), jetons vérifiés, rôles d'agence ; mode simulé refusé au démarrage sans réglage explicite | `SecurityBackendE2ETest` (CA-SEC-002) |
| Toutes | Limites de débit, en-têtes de sécurité, jeton CSRF, ports internes fermés, secrets hors du dépôt | `03_architecture/08_securite_multi_agence.md` § 5 |
| Toutes | Analyse des dépendances et du code à chaque PR et chaque semaine | workflow `security-scan` |

## 3. Obligations encore à remplir

| Obligation | Ce qui manque | Qui |
|---|---|---|
| OB-02 | Déclaration ou autorisation CNDP | Adel, avec le juriste (à trouver) |
| OB-03 | Procédure écrite pour répondre à la demande d'une personne (et non d'une agence) dans le délai légal | Juriste, puis équipe Atlas |
| OB-04 | Durées de conservation par type de donnée, et purge automatique (journaux techniques : fait, 24 mois) | Juriste pour les autres durées, puis développement |
| OB-05 | Procédure de notification de fuite (qui, sous quel délai) ; la fiche d'incident a déjà la case | Juriste |
| OB-06 | Relecture du modèle de mandat par un avocat ; ensuite activer la signature en ligne | Avocat (à trouver) |
| Toutes | Pages légales relues et publiées (aujourd'hui en brouillon et non indexées) | Juriste |
| Toutes | Test d'intrusion avant ou peu après le lancement | Prestataire à choisir |

## 4. Revue

Ce document se relit à chaque nouvelle donnée personnelle collectée, à chaque nouveau prestataire qui reçoit des données (Meta, Twilio, Stripe, Google, Microsoft) et au moins une fois par trimestre.
