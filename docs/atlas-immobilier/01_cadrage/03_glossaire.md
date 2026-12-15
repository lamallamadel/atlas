# Glossaire (métier & produit)

> **Statut**: Stable (référence)  
> **Dernière vérification**: 2026-12-15 (termes de la comptabilité de l'agence, SF-25)  
> **Source of truth**: Oui (terminologie — alignement docs + UI + API)  
> **Dépendances**:  
- `docs/atlas-immobilier/02_fonctionnel/00_nomenclature_codes.md`  
- `docs/atlas-immobilier/02_fonctionnel/03_referentiels_workflows_modulables.md`

Termes arabes de la vitrine : voir `06_glossaire_arabe.md`.

## A
**Annonce (Annonce)** : bien publié (vente/location) avec médias, prix, géolocalisation, attributs, et règles de qualité.  
**Agent / Conseiller** : utilisateur opérationnel qui qualifie les Dossiers, planifie RDV et convertit.  
**AuditEvent** : événement immuable retraçant une action sensible (qui/quoi/quand + diff optionnel).  
**API publique** : accès aux dossiers de l'agence par clé d'API et webhooks (`/api/public/v1`), réservé à l'option `addon.public_api`, coupé par défaut dans le code ; prévu au lancement (Should, décision du 2026-12-15) pour Zapier et Make (SF-12).  
**Accès anticipé** : état d'une intégration proposée seulement aux comptes inscrits comme testeurs, tant que l'éditeur (Google) ne l'a pas vérifiée (SF-15).  
**Adresse de capture** : adresse e-mail propre à une agence, mise en copie cachée des e-mails envoyés depuis Atlas en mode envoi seul, pour rattacher les réponses aux dossiers (SF-17).  
**Apporteur d'affaires** : voir Partenaire.  
**Attribution** : lien enregistré entre un parrain ou un partenaire et une agence qu'il a recommandée ; statuts En attente, Qualifiée, Rejetée, Annulée (SF-14).  
**Avoir (facture d'agence)** : document émis par le logiciel comptable de l'agence pour annuler tout ou partie d'une facture émise ; une facture n'est jamais modifiée ni supprimée (SF-25).  
**Avoir de parrainage** : mois d'abonnement offert au parrain, appliqué en ligne négative sur sa facture, jamais versé en argent (SF-14).  

## B
**Bien (`property`)** : le logement ou terrain d'un propriétaire, décrit une fois dans son espace. Une ou plusieurs annonces le diffusent (la sienne, celles des agences mandatées).  
**Bourse aux mandats** : écran Pro listant, de façon anonymisée, les demandes d'accompagnement des propriétaires de la zone de l'agence.  
**Boîte d'envoi (outbox)** : file où s'écrit tout message sortant avant d'être envoyé, avec reprise et journal (ADR 0001).  

## C
**Case / Dossier** : unité centrale de suivi (prospect + intention + pipeline + timeline). Un Dossier porte un `case_type_code` et un `status_code`.  
**Consentement** : preuve qu’une personne accepte d’être contactée (et éventuellement de recevoir du marketing), stockée et auditée.  
**CRM** : espace Pro de traitement des Dossiers (pipeline, tâches, notes, reporting).  
**CASA** : audit de sécurité annuel par un auditeur agréé, exigé par Google pour une application qui lit les e-mails Gmail (SF-17).  
**Connexion (intégration)** : lien autorisé entre Atlas et un compte d'un éditeur tiers. *Personnelle* quand un membre relie son propre compte (agenda, e-mail, contacts, fichiers) ; *d'agence* quand l'administrateur relie un compte partagé (HubSpot, Slack, Teams, Notion) (SF-15).  
**CGNC** : Code général de normalisation comptable, le plan comptable marocain ; les écritures sont générées par le logiciel comptable de l'agence, pas par Atlas (SF-25).  
**Comptable (rôle)** : rôle proposé (`ACCOUNTANT`) qui valide les demandes de facture, émet les avoirs, saisit les règlements et traite la revue comptable, sans relier le logiciel (SF-25).  
**Coop Habitat** : module de groupement (membres, cotisations, allocation, projet) nécessitant gouvernance et conformité.

## D
**Demande de facture d'honoraires** : facture préparée dans Atlas depuis un dossier gagné et son mandat, sans numéro légal ; le logiciel comptable de l'agence l'émet et rend son numéro (SF-25).  
**Demande d'accompagnement** : demande ouverte par un propriétaire pour trouver un agent (objectif, prix, délai, services, commission envisagée) ; reçoit des propositions d'agences.  
**Diffusion (flux)** : flux XML des annonces publiées lus par Mubawab et Avito.  
**Déduplication** : détection de doublons (annonce ou dossier) via règles/empreintes (téléphone, zone, contenu, médias).  
**Dictionnaire de données** : définition des champs et contraintes du modèle (voir doc technique dédiée).  

## E
**Espace propriétaire** : partie de l'application réservée aux comptes `OWNER` : biens, annonce, contacts, visites, propositions, mandats.  
**Espace client** : pages que le client final ouvre depuis un lien personnel (90 jours) pour suivre son dossier, sans compte (SF-12).  

## F
**Fenêtre de 24 h** : délai après le dernier message du client pendant lequel l'agent peut lui répondre librement sur WhatsApp ; au-delà, seul un modèle approuvé par Meta peut partir (SF-09).  
**Filleule (agence)** : agence recommandée par un parrain ou un partenaire ; elle profite d'un essai plus long (SF-14).  
**Feature flag / Entitlement** : activation/désactivation d’un module pour une organisation + quotas/limites.  
**Financement** : parcours de pré‑qualification et routage vers partenaires (courtiers/banques).

## G
**Gestion locative** : gestion opérationnelle d’une location (quittances, incidents, maintenance, prestataires).  
**Gouvernance** : règles et preuves de décision (PV) dans le cadre de projets ou coop.

## I
**ICE** : Identifiant commun de l'entreprise, 15 chiffres, obligatoire sur la facture d'un client entreprise, avec l'IF et le RC (SF-25).  

## L
**Lead-to-Deal** : chaîne complète contact → qualification → RDV → offre → closing, instrumentée par la timeline/audit.  
**Logiciel comptable** : logiciel que l'agence relie à Atlas (Odoo d'abord, Hisab ensuite) ; il émet les factures et génère les écritures CGNC (SF-25).  
**Lot** : unité vendue/allouée dans un programme neuf ou un projet coop.

## M
**Machine à états** : validation contrôlée des transitions de statut (voir doc workflow).  
**Marque blanche** : présentation de l'agence à son nom devant ses clients (logo, en-têtes ; couleurs et domaine propre côté serveur) (SF-13).  
**Mandat** : accord par lequel un propriétaire confie la vente ou la location de son bien à une agence. **Simple** : plusieurs agences possibles et le propriétaire garde le droit de vendre ; **exclusif** : une seule agence pendant sa durée. Ce n'est pas une procuration.  
**Modération** : processus de revue/suspension/retrait d’annonces en cas de fraude, doublon, non‑conformité.  
**Mode observation** : un module IA calcule et journalise sans rien pousser à l'agent, tant que l'agence ne le passe pas en mode actif (SF-10).  
**Multi‑tenancy (`org_id`)** : isolation stricte des données par organisation.

## N
**Neuf / Promoteur** : programmes et lots, avec disponibilité et suivi showroom.

## O
**Organisation personnelle** : organisation (`org_type = OWNER`) créée pour chaque propriétaire, dont il est l'unique membre (ADR 0005).  

## P
**Pipeline** : enchaînement de statuts d’un Dossier (ex: `CRM_NEW` → … → `CRM_CLOSED_WON/LOST`), défini par workflow.  
**Palier** : formule commerciale (Essentiel, Agence, Réseau) qui fixe le prix et le nombre d'utilisateurs (SF-08).  
**Parrain** : agence cliente qui recommande Atlas à une autre agence avec son lien ou son code de parrainage (SF-14).  
**Partenaire** : société ou auto-entrepreneur qui recommande Atlas aux agences sous contrat d'apporteur d'affaires et reçoit une prime par agence devenue cliente (SF-14).  
**Prime partenaire** : récompense unique due à un partenaire quand une agence qu'il a recommandée devient cliente, versée chaque trimestre contre facture (SF-14).  
**Prix fondateur** : remise de lancement décidée le 2026-12-14 pour les premières agences clientes ; paramètres dans le journal des décisions, hors dépôt (SF-08).  
**Proposition** : réponse d'une agence à une demande d'accompagnement (type et durée de mandat, commission, services, estimation, message).  

## R
**RDV (Appointment)** : visite/appel planifié, lié à un Dossier et potentiellement à une Annonce.  
**Revue comptable** : écran où l'administrateur ou le comptable traite les opérations rejetées par le logiciel comptable ou en échec : relancer, lier, marquer traité, annuler (SF-25).  
**Référentiel** : liste de codes stables tenant‑scopés (statuts, raisons, types) stockée en base.  

## S
**Signature électronique simple** : signature d'un document en ligne au sens de la loi 43-20 : code à usage unique pour le propriétaire, consentement coché pour l'agent, preuves en annexe (SF-07, ADR 0012).  

## T
**Timeline** : historique consolidé d’un Dossier (messages, événements, tâches, RDV, décisions).  
**Trust layer** : ensemble des mécanismes de confiance (qualité, dédup, modération, badges, KYC).  

## V
**Vérifié Atlas** : mention de confiance d'une annonce ; la page `/verifie/<id>` dit ce qu'Atlas a contrôlé et si l'annonce est encore en ligne (SF-01, SF-05).  

## W
**WhatsApp-first** : UX orientée WhatsApp (capture, suivi, messagerie par l'API officielle de Meta, SF-09).
